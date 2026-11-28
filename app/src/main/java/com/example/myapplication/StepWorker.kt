package com.example.myapplication

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class DayRecord(
    val id: String,          // Для истории это dateKey ("2026-11-26"), для избранного — уникальный ID
    val dateKey: String,     // "2026-11-26"
    val steps: Int,
    val stepLengthCm: Int,   // Длина шага на момент сохранения (или текущая)
    val note: String = ""    // Необязательная заметка для сохранённых
) {
    val distanceKm: Float
        get() = if (stepLengthCm > 0) (steps * stepLengthCm) / 100_000f else 0f
}

data class MonthStat(
    val monthKey: String,    // "2026-11"
    val totalSteps: Long,
    val activeDays: Int
) {
    val averageSteps: Int
        get() = if (activeDays > 0) (totalSteps / activeDays).toInt() else 0
}

data class BestDayRecord(
    val dateKey: String,
    val steps: Int
)

// Общий помощник для работы с датой и сохранением шагов
object StepStorage {
    private val storageDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val uiDateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    private val monthStorageFormat = SimpleDateFormat("yyyy-MM", Locale.getDefault())
    private val monthUiFormat = SimpleDateFormat("LLLL yyyy", Locale("ru"))

    const val MAX_SAVED_RECORDS = 10
    const val EQUATOR_KM = 40_075

    fun getCurrentDateKey(): String {
        storageDateFormat.timeZone = TimeZone.getDefault()
        return storageDateFormat.format(Date())
    }

    fun formatDateForUi(dateKey: String): String {
        return try {
            val parsed = storageDateFormat.parse(dateKey)
            if (parsed != null) uiDateFormat.format(parsed) else dateKey
        } catch (e: Exception) {
            dateKey
        }
    }

    // Переводит "2026-11" в "ноябрь 2026"
    fun formatMonthForUi(monthKey: String): String {
        return try {
            val parsed = monthStorageFormat.parse(monthKey)
            if (parsed != null) monthUiFormat.format(parsed).lowercase() else monthKey
        } catch (e: Exception) {
            monthKey
        }
    }

    fun updateStepsFromSensor(context: Context, totalSinceBoot: Int): Int {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val today = getCurrentDateKey()
        val lastSensorValue = prefs.getInt("last_sensor_value", -1)
        val savedStepsToday = prefs.getInt("steps_$today", 0)

        // Вычисляем, сколько новых шагов прибавилось с прошлого замера
        val deltaSteps = when {
            lastSensorValue == -1 -> 0 // Самый первый запуск приложения в жизни
            totalSinceBoot >= lastSensorValue -> totalSinceBoot - lastSensorValue // Обычная ходьба
            else -> totalSinceBoot // Телефон перезагрузился! Датчик пошёл с нуля, всё текущее — новые шаги
        }

        val updatedStepsToday = savedStepsToday + deltaSteps

        val editor = prefs.edit()
        editor.putInt("last_sensor_value", totalSinceBoot)
        editor.putInt("steps_$today", updatedStepsToday)

        // Прибавляем к общему пробегу за всё время (если задана длина шага)
        val stepLengthCm = prefs.getInt("step_length_cm", 0)
        if (deltaSteps > 0 && stepLengthCm > 0) {
            val addedMeters = (deltaSteps * stepLengthCm) / 100.0
            val totalMeters = prefs.getFloat("total_distance_meters", 0f) + addedMeters.toFloat()
            editor.putFloat("total_distance_meters", totalMeters)
        }

        val bestSteps = prefs.getInt("best_day_steps", 0)
        if (updatedStepsToday > bestSteps) {
            editor.putInt("best_day_steps", updatedStepsToday)
            editor.putString("best_day_date", today)
        }

        // Если прогулка запущена, но стартовое значение датчика ещё не зафиксировано — фиксируем сейчас
        if (prefs.getBoolean("walk_is_active", false) && prefs.getInt("walk_start_sensor", -1) == -1) {
            editor.putInt("walk_start_sensor", totalSinceBoot)
        }

        editor.apply()
        cleanupOldHistory(prefs)
        return updatedStepsToday
    }

    fun getTotalDistanceKm(context: Context): Float {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        return prefs.getFloat("total_distance_meters", 0f) / 1000f
    }

    // Проверяет, достигнута ли новая круглая веха (каждые 100 км и 40 075 км — экватор)
    // Возвращает число км для поздравления или null, если нового рекорда пока нет
    fun checkAndMarkNewMilestone(context: Context): Int? {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val totalKm = getTotalDistanceKm(context).toInt()
        val lastCelebrated = prefs.getInt("last_celebrated_km", 0)

        // Проверяем экватор (40 075 км)
        if (totalKm >= EQUATOR_KM && lastCelebrated < EQUATOR_KM) {
            prefs.edit().putInt("last_celebrated_km", EQUATOR_KM).apply()
            return EQUATOR_KM
        }

        // Проверяем каждые 100 км (100, 200, 300...)
        val currentHundred = (totalKm / 100) * 100
        if (currentHundred >= 100 && currentHundred > lastCelebrated) {
            prefs.edit().putInt("last_celebrated_km", currentHundred).apply()
            return currentHundred
        }

        return null
    }

    fun getMonthlyHistory(context: Context): List<DayRecord> {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val currentStepLength = prefs.getInt("step_length_cm", 0)

        return prefs.all.keys
            .filter { it.startsWith("steps_") }
            .map { key ->
                val dateKey = key.removePrefix("steps_")
                val steps = prefs.getInt(key, 0)
                DayRecord(
                    id = dateKey,
                    dateKey = dateKey,
                    steps = steps,
                    stepLengthCm = currentStepLength
                )
            }
            .sortedByDescending { it.dateKey }
            .take(30)
    }

    // Собирает статистику по всем месяцам (из архива + из текущих 30 дней)
    fun getAllMonthsStats(context: Context): List<MonthStat> {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val stepsByMonth = mutableMapOf<String, Long>()
        val daysByMonth = mutableMapOf<String, Int>()

        // 1. Сначала берём архивные месяцы (старше 30 дней)
        prefs.all.keys.filter { it.startsWith("archive_month_steps_") }.forEach { key ->
            val monthKey = key.removePrefix("archive_month_steps_")
            stepsByMonth[monthKey] = prefs.getLong(key, 0L)
            daysByMonth[monthKey] = prefs.getInt("archive_month_days_$monthKey", 0)
        }

        // 2. Прибавляем актуальные дни из последних 30 дней
        prefs.all.keys.filter { it.startsWith("steps_") }.forEach { key ->
            val dateKey = key.removePrefix("steps_") // "2026-11-27"
            if (dateKey.length >= 7) {
                val monthKey = dateKey.substring(0, 7) // "2026-11"
                val steps = prefs.getInt(key, 0)
                stepsByMonth[monthKey] = (stepsByMonth[monthKey] ?: 0L) + steps
                daysByMonth[monthKey] = (daysByMonth[monthKey] ?: 0) + 1
            }
        }

        return stepsByMonth.keys
            .sortedDescending()
            .map { monthKey ->
                MonthStat(
                    monthKey = monthKey,
                    totalSteps = stepsByMonth[monthKey] ?: 0L,
                    activeDays = daysByMonth[monthKey] ?: 0
                )
            }
    }

    // Перед удалением дней старше 30 дней переносим их шаги в вечный архив месяца
    private fun cleanupOldHistory(prefs: android.content.SharedPreferences) {
        val allDates = prefs.all.keys
            .filter { it.startsWith("steps_") }
            .map { it.removePrefix("steps_") }
            .sortedDescending()

        if (allDates.size > 30) {
            val editor = prefs.edit()
            allDates.drop(30).forEach { oldDate ->
                val oldSteps = prefs.getInt("steps_$oldDate", 0)
                if (oldDate.length >= 7) {
                    val monthKey = oldDate.substring(0, 7)
                    val archivedSteps = prefs.getLong("archive_month_steps_$monthKey", 0L) + oldSteps
                    val archivedDays = prefs.getInt("archive_month_days_$monthKey", 0) + 1
                    editor.putLong("archive_month_steps_$monthKey", archivedSteps)
                    editor.putInt("archive_month_days_$monthKey", archivedDays)
                }
                editor.remove("steps_$oldDate")
                editor.remove("baseline_$oldDate")
            }
            editor.apply()
        }
    }

    fun getSavedRecords(context: Context): List<DayRecord> {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("saved_records_list", "") ?: ""
        if (raw.isBlank()) return emptyList()

        return raw.lines().mapNotNull { line ->
            val parts = line.split("|||")
            if (parts.size >= 4) {
                DayRecord(
                    id = parts[0],
                    dateKey = parts[1],
                    steps = parts[2].toIntOrNull() ?: 0,
                    stepLengthCm = parts[3].toIntOrNull() ?: 0,
                    note = parts.getOrElse(4) { "" }
                )
            } else null
        }
    }

    fun addSavedRecord(context: Context, record: DayRecord) {
        val currentList = getSavedRecords(context).toMutableList()
        while (currentList.size >= MAX_SAVED_RECORDS) {
            currentList.removeAt(0)
        }
        currentList.add(record.copy(id = System.currentTimeMillis().toString()))
        saveRecordsList(context, currentList)
    }

    fun deleteSavedRecord(context: Context, recordId: String) {
        val updated = getSavedRecords(context).filterNot { it.id == recordId }
        saveRecordsList(context, updated)
    }

    private fun saveRecordsList(context: Context, list: List<DayRecord>) {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val serialized = list.joinToString("\n") { rec ->
            val cleanNote = rec.note.replace("|||", " ").replace("\n", " ").trim()
            "${rec.id}|||${rec.dateKey}|||${rec.steps}|||${rec.stepLengthCm}|||$cleanNote"
        }
        prefs.edit().putString("saved_records_list", serialized).apply()
    }

    fun getBestDayRecord(context: Context): BestDayRecord? {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val steps = prefs.getInt("best_day_steps", 0)
        val dateKey = prefs.getString("best_day_date", "") ?: ""
        return if (steps > 0 && dateKey.isNotEmpty()) BestDayRecord(dateKey, steps) else null
    }

    // Выгружает все данные приложения в JSON-строку для сохранения в файл
    fun exportBackupToJson(context: Context): String {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val root = org.json.JSONObject()

        prefs.all.forEach { (key, value) ->
            // Не сохраняем сырое значение датчика конкретного телефона, чтобы на новом устройстве не было сбоя
            if (key != "last_sensor_value" && value != null) {
                val item = org.json.JSONObject()
                when (value) {
                    is Int -> { item.put("type", "Int"); item.put("val", value) }
                    is Long -> { item.put("type", "Long"); item.put("val", value) }
                    is Float -> { item.put("type", "Float"); item.put("val", value.toDouble()) }
                    is String -> { item.put("type", "String"); item.put("val", value) }
                    is Boolean -> { item.put("type", "Boolean"); item.put("val", value) }
                }
                root.put(key, item)
            }
        }
        return root.toString(2)
    }

    // Восстанавливает данные из JSON-строки
    fun importBackupFromJson(context: Context, jsonString: String): Boolean {
        return try {
            val root = org.json.JSONObject(jsonString)
            val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            editor.clear()

            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = root.getJSONObject(key)
                when (item.getString("type")) {
                    "Int" -> editor.putInt(key, item.getInt("val"))
                    "Long" -> editor.putLong(key, item.getLong("val"))
                    "Float" -> editor.putFloat(key, item.getDouble("val").toFloat())
                    "String" -> editor.putString(key, item.getString("val"))
                    "Boolean" -> editor.putBoolean(key, item.getBoolean("val"))
                }
            }
            editor.apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    // --- Режим «Прогулка / Замер» ---
    fun startWalk(context: Context) {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        val currentSensor = prefs.getInt("last_sensor_value", -1)
        prefs.edit()
            .putBoolean("walk_is_active", true)
            .putLong("walk_start_time", System.currentTimeMillis())
            .putInt("walk_start_sensor", currentSensor)
            .apply()
    }

    fun isWalkActive(context: Context): Boolean {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("walk_is_active", false)
    }

    fun getWalkStartTime(context: Context): Long {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        return prefs.getLong("walk_start_time", 0L)
    }

    fun getCurrentWalkSteps(context: Context): Int {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("walk_is_active", false)) return 0
        val startSensor = prefs.getInt("walk_start_sensor", -1)
        val currentSensor = prefs.getInt("last_sensor_value", -1)
        return if (startSensor != -1 && currentSensor >= startSensor) {
            currentSensor - startSensor
        } else 0
    }

    fun stopWalk(context: Context) {
        val prefs = context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("walk_is_active", false)
            .remove("walk_start_time")
            .remove("walk_start_sensor")
            .apply()
    }
}

// Тихий фоновый сборщик, который просыпается раз в 1 час
class StepSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        // Проверяем разрешение
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.ACTIVITY_RECOGNITION
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return Result.success()
        }

        val sensorManager = applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return Result.success()

        // Просыпаемся максимум на 3 секунды, чтобы считать текущее значение датчика
        val sensorValue = withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        val value = event?.values?.get(0)?.toInt()
                        if (value != null && continuation.isActive) {
                            sensorManager.unregisterListener(this)
                            continuation.resume(value)
                        }
                    }
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                }
                sensorManager.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
                continuation.invokeOnCancellation { sensorManager.unregisterListener(listener) }
            }
        }

        if (sensorValue != null) {
            StepStorage.updateStepsFromSensor(applicationContext, sensorValue)
        }

        return Result.success()
    }

    companion object {
        // Запускает периодическую задачу раз в 1 час
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<StepSyncWorker>(1, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "hourly_step_sync",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}