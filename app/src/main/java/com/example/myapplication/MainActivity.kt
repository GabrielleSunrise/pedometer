package com.example.myapplication

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import kotlin.math.roundToInt

// Твои кастомные цвета (можешь заменить HEX-код на любой свой)
private val LightColors = lightColorScheme(
    primary = Color(0xFF00796B),        // Глубокий бирюзово-зеленый
    onPrimary = Color.White,
    secondary = Color(0xFF26A69A),
    secondaryContainer = Color(0xFFB2DFDB),     // Нежно-бирюзовый фон активной вкладки
    onSecondaryContainer = Color(0xFF004D40)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DB6AC),
    onPrimary = Color.Black,
    secondary = Color(0xFF80CBC4),
    secondaryContainer = Color(0xFF004D40),
    onSecondaryContainer = Color(0xFFB2DFDB)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Делаем контент на весь экран, чтобы статус-бар не красился в фиолетовый
        WindowCompat.setDecorFitsSystemWindows(window, false)
        StepSyncWorker.schedule(this)

        setContent {
            val darkTheme = isSystemInDarkTheme()
            val view = LocalView.current

            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as Activity).window
                    window.statusBarColor = android.graphics.Color.TRANSPARENT
                    window.navigationBarColor = android.graphics.Color.TRANSPARENT
                    // Делаем иконки статус-бара темными в светлой теме и светлыми в темной
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = !darkTheme
                    insetsController.isAppearanceLightNavigationBars = !darkTheme
                }
            }

            MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainAppNavigation()
                }
            }
        }
    }
}

@Composable
fun MainAppNavigation() {
    val context = LocalContext.current
    // 0 = Сегодня, 1 = История, 2 = Сохранённые, 3 = Статистика
    var selectedTab by remember { mutableIntStateOf(0) }
    var milestoneKm by remember { mutableStateOf<Int?>(null) }

    // Проверяем при открытии приложения, не достигнута ли новая круглая дата (100 км, 200 км... или экватор)
    LaunchedEffect(Unit) {
        milestoneKm = StepStorage.checkAndMarkNewMilestone(context)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null) },
                    label = { Text("Сегодня") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text("История") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                    label = { Text("Сохранённые") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                    label = { Text("Статистика") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> PedometerScreen(onMilestoneReached = { km -> milestoneKm = km })
                1 -> HistoryScreen()
                2 -> SavedRecordsScreen()
                3 -> StatsScreen()
            }
        }
    }

    // Поздравительный попап при достижении 100 км, 200 км... или экватора Земли!
    milestoneKm?.let { km ->
        val isEquator = km >= StepStorage.EQUATOR_KM
        AlertDialog(
            onDismissRequest = { milestoneKm = null },
            title = {
                Text(if (isEquator) "Невероятное достижение!" else "Новый рубеж: $km км!")
            },
            text = {
                Text(
                    if (isEquator) {
                        "Поздравляем, вы обошли Землю по экватору (40 075 км) с Шагомером!"
                    } else {
                        "Поздравляем! Вы прошли уже $km км с Шагомером. Так держать!"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { milestoneKm = null }) {
                    Text("Ура!")
                }
            }
        )
    }
}
@Composable
fun PedometerScreen(onMilestoneReached: (Int) -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences("pedometer_prefs", Context.MODE_PRIVATE) }

    var currentDateKey by remember { mutableStateOf(StepStorage.getCurrentDateKey()) }
    var todaySteps by remember { mutableIntStateOf(prefs.getInt("steps_$currentDateKey", 0)) }

    // 0 означает, что длина шага еще не задана
    var stepLengthCm by remember { mutableIntStateOf(prefs.getInt("step_length_cm", 0)) }
    var showStepDialog by remember { mutableStateOf(false) }
    var showSaveTodayDialog by remember { mutableStateOf(false) }

    // Состояния для режима «Прогулка»
    var isWalkActive by remember { mutableStateOf(StepStorage.isWalkActive(context)) }
    var walkSteps by remember { mutableIntStateOf(StepStorage.getCurrentWalkSteps(context)) }
    var walkElapsedSec by remember { mutableLongStateOf(0L) }

    // Для попапа после завершения прогулки: Triple(шаги, длительность_в_минутах, дата)
    var finishedWalkSummary by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var walkRecordToSave by remember { mutableStateOf<Pair<DayRecord, String>?>(null) }

    // Секундомер прогулки (тикает каждую секунду, пока прогулка активна)
    LaunchedEffect(isWalkActive) {
        while (isWalkActive) {
            val start = StepStorage.getWalkStartTime(context)
            if (start > 0L) {
                walkElapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            }
            walkSteps = StepStorage.getCurrentWalkSteps(context)
            kotlinx.coroutines.delay(1000L)
        }
    }

    var savedCount by remember { mutableIntStateOf(StepStorage.getSavedRecords(context).size) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            snackbarMessage = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val actualDate = StepStorage.getCurrentDateKey()
                if (actualDate != currentDateKey) {
                    currentDateKey = actualDate
                    todaySteps = prefs.getInt("steps_$actualDate", 0)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var hasPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    var sensorStatus by remember { mutableStateOf("Ожидание датчика...") }

    DisposableEffect(hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose {}

        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val stepSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)

        if (stepSensor == null) {
            sensorStatus = "Датчик шагов не найден на устройстве"
            return@DisposableEffect onDispose {}
        }

        sensorStatus = "Датчик активен"

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val totalSinceBoot = event?.values?.get(0)?.toInt() ?: return
                val steps = StepStorage.updateStepsFromSensor(context, totalSinceBoot)
                currentDateKey = StepStorage.getCurrentDateKey()
                todaySteps = steps
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        val totalSinceBoot = event?.values?.get(0)?.toInt() ?: return
                        val steps = StepStorage.updateStepsFromSensor(context, totalSinceBoot)
                        currentDateKey = StepStorage.getCurrentDateKey()
                        todaySteps = steps

                        if (StepStorage.isWalkActive(context)) {
                            walkSteps = StepStorage.getCurrentWalkSteps(context)
                        }

                        // Проверяем на ходу, не достигнут ли новый рубеж (100 км, 200 км... или экватор)
                        val newMilestone = StepStorage.checkAndMarkNewMilestone(context)
                        if (newMilestone != null) {
                            onMilestoneReached(newMilestone)
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        sensorManager.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_FASTEST)
        onDispose { sensorManager.unregisterListener(listener) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Сегодня, ${StepStorage.formatDateForUi(currentDateKey)}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "$todaySteps",
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "шагов",
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(32.dp))

            // Блок расстояния и длины шага
            if (stepLengthCm <= 0) {
                Text(
                    text = "Укажите длину шага, чтобы приложение могло считать расстояние",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Указать длину шага",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showStepDialog = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            } else {
                val distanceKm = (todaySteps * stepLengthCm) / 100_000f
                Text(
                    text = String.format(Locale.getDefault(), "%.2f км", distanceKm),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Изменить длину шага",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDecoration = TextDecoration.Underline
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showStepDialog = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Кнопка сохранения сегодняшнего дня
            FilledTonalButton(
                onClick = {
                    savedCount = StepStorage.getSavedRecords(context).size
                    showSaveTodayDialog = true
                }
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkAdd,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Сохранить сегодняшний день")
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Блок режима «Прогулка / Замер»
            if (!isWalkActive) {
                OutlinedButton(
                    onClick = {
                        StepStorage.startWalk(context)
                        walkSteps = 0
                        walkElapsedSec = 0L
                        isWalkActive = true
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Начать прогулку")
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val mins = walkElapsedSec / 60
                        val secs = walkElapsedSec % 60
                        val timeFormatted = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

                        Text(
                            text = "Идёт прогулка • $timeFormatted",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        val walkKmText = if (stepLengthCm > 0) {
                            val km = (walkSteps * stepLengthCm) / 100_000f
                            " (${String.format(Locale.getDefault(), "%.2f км", km)})"
                        } else ""

                        Text(
                            text = "$walkSteps шагов$walkKmText",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                val finalSteps = StepStorage.getCurrentWalkSteps(context)
                                val durationMins = ((walkElapsedSec + 30) / 60).toInt().coerceAtLeast(1)
                                StepStorage.stopWalk(context)
                                isWalkActive = false
                                finishedWalkSummary = Triple(finalSteps, durationMins, currentDateKey)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Завершить")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = sensorStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = {
                    permissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                }) {
                    Text("Разрешить доступ к шагам")
                }
            }
        }

        // Всплывающее уведомление снизу после сохранения
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Попап настройки длины шага с тумблером "Вручную / По росту"
    if (showStepDialog) {
        StepLengthDialog(
            currentStepCm = stepLengthCm,
            onDismiss = { showStepDialog = false },
            onSave = { newStepCm ->
                stepLengthCm = newStepCm
                prefs.edit().putInt("step_length_cm", newStepCm).apply()
                showStepDialog = false
            }
        )
    }

    // Попап сохранения сегодняшнего результата
    if (showSaveTodayDialog) {
        val todayRecord = DayRecord(
            id = currentDateKey,
            dateKey = currentDateKey,
            steps = todaySteps,
            stepLengthCm = stepLengthCm
        )
        SaveRecordDialog(
            record = todayRecord,
            savedCount = savedCount,
            onDismiss = { showSaveTodayDialog = false },
            onConfirmSave = { note ->
                StepStorage.addSavedRecord(context, todayRecord.copy(note = note))
                savedCount = StepStorage.getSavedRecords(context).size
                showSaveTodayDialog = false
                snackbarMessage = "Сегодняшний результат сохранён"
            }
        )
    }

    // Попап с итогами завершённой прогулки
    finishedWalkSummary?.let { (wSteps, durationMins, dateKey) ->
        AlertDialog(
            onDismissRequest = { finishedWalkSummary = null },
            title = { Text("Прогулка завершена") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Длительность: $durationMins мин")
                    Text("Пройдено шагов: $wSteps", fontWeight = FontWeight.SemiBold)
                    if (stepLengthCm > 0) {
                        val wKm = (wSteps * stepLengthCm) / 100_000f
                        Text("Расстояние: ${String.format(Locale.getDefault(), "%.2f км", wKm)}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val rec = DayRecord(
                        id = dateKey,
                        dateKey = dateKey,
                        steps = wSteps,
                        stepLengthCm = stepLengthCm
                    )
                    savedCount = StepStorage.getSavedRecords(context).size
                    walkRecordToSave = rec to "Прогулка ($durationMins мин)"
                    finishedWalkSummary = null
                }) {
                    Text("В сохранённые")
                }
            },
            dismissButton = {
                TextButton(onClick = { finishedWalkSummary = null }) {
                    Text("Закрыть")
                }
            }
        )
    }

    // Попап сохранения прогулки (если нажали «В сохранённые»)
    walkRecordToSave?.let { (record, defaultNote) ->
        SaveRecordDialog(
            record = record,
            savedCount = savedCount,
            initialNote = defaultNote,
            onDismiss = { walkRecordToSave = null },
            onConfirmSave = { note ->
                StepStorage.addSavedRecord(context, record.copy(note = note))
                savedCount = StepStorage.getSavedRecords(context).size
                walkRecordToSave = null
                snackbarMessage = "Прогулка сохранена"
            }
        )
    }
}
@Composable
fun StepLengthDialog(
    currentStepCm: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
// false = Вручную, true = По росту
    var calculateByHeight by remember { mutableStateOf(false) }
    var manualInput by remember {
        mutableStateOf(if (currentStepCm > 0) currentStepCm.toString() else "")
    }
    var heightInput by remember { mutableStateOf("") }
// Расчет шага по росту (формула: рост * 0.415)
    val calculatedFromHeight = heightInput.toIntOrNull()?.let { height ->
        if (height in 100..230) (height * 0.415).roundToInt() else null
    }
    val resultStepCm = if (calculateByHeight) {
        calculatedFromHeight
    } else {
        manualInput.toIntOrNull()?.takeIf { it in 30..150 }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Длина шага") },
        text = {
            Column {
                // Тумблер (сегментированная кнопка) выбора способа
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !calculateByHeight,
                        onClick = { calculateByHeight = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text("Вручную")
                    }
                    SegmentedButton(
                        selected = calculateByHeight,
                        onClick = { calculateByHeight = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text("По росту")
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (!calculateByHeight) {
                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = { if (it.length <= 3) manualInput = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Длина шага (см)") },
                        placeholder = { Text("Например, 70") },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = heightInput,
                        onValueChange = { if (it.length <= 3) heightInput = it.filter { ch -> ch.isDigit() } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Ваш рост (см)") },
                        placeholder = { Text("Например, 170") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (calculatedFromHeight != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Расчётная длина шага: $calculatedFromHeight см",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = resultStepCm != null,
                onClick = { resultStepCm?.let { onSave(it) } }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}