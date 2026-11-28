package com.example.myapplication

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun HistoryScreen() {
    val context = LocalContext.current
    val historyList by remember { mutableStateOf(StepStorage.getMonthlyHistory(context)) }
    var savedCount by remember { mutableIntStateOf(StepStorage.getSavedRecords(context).size) }

    var selectedDetailRecord by remember { mutableStateOf<DayRecord?>(null) }
    var recordToSave by remember { mutableStateOf<DayRecord?>(null) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            snackbarMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = "История (30 дней)",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Нажмите на день для деталей или на иконку, чтобы сохранить результат",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            // График за последние 7 дней (крайний правый столбик — текущий день)
            LastSevenDaysChart(historyList = historyList)

            Spacer(modifier = Modifier.height(12.dp))

            if (historyList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "История пока пуста",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(historyList, key = { it.id }) { record ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedDetailRecord = record },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = StepStorage.formatDateForUi(record.dateKey),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val kmText = if (record.stepLengthCm > 0) {
                                        " • " + String.format(Locale.getDefault(), "%.2f км", record.distanceKm)
                                    } else ""
                                    Text(
                                        text = "${record.steps} шагов$kmText",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(onClick = {
                                    savedCount = StepStorage.getSavedRecords(context).size
                                    recordToSave = record
                                }) {
                                    Icon(
                                        imageVector = Icons.Outlined.BookmarkAdd,
                                        contentDescription = "Сохранить результат",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    selectedDetailRecord?.let { record ->
        RecordDetailsDialog(
            record = record,
            title = "Статистика за ${StepStorage.formatDateForUi(record.dateKey)}",
            onDismiss = { selectedDetailRecord = null }
        )
    }

    recordToSave?.let { record ->
        SaveRecordDialog(
            record = record,
            savedCount = savedCount,
            onDismiss = { recordToSave = null },
            onConfirmSave = { note ->
                StepStorage.addSavedRecord(context, record.copy(note = note))
                savedCount = StepStorage.getSavedRecords(context).size
                recordToSave = null
                snackbarMessage = "Результат за ${StepStorage.formatDateForUi(record.dateKey)} сохранён"
            }
        )
    }
}

@Composable
fun LastSevenDaysChart(historyList: List<DayRecord>) {
    // Формируем список ровно из 7 последних календарных дней (от 6 дней назад до сегодня)
    val last7Days = remember(historyList) {
        val stepsMap = historyList.associate { it.dateKey to it.steps }
        val storageFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val shortLabelFmt = SimpleDateFormat("dd.MM", Locale.getDefault())

        (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
            val key = storageFmt.format(cal.time)
            val label = if (daysAgo == 0) "Сег." else shortLabelFmt.format(cal.time)
            Triple(label, stepsMap[key] ?: 0, daysAgo == 0)
        }
    }

    val maxSteps = (last7Days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(100)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(
                text = "Последние 7 дней",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                last7Days.forEach { (label, steps, isToday) ->
                    val fraction = (steps.toFloat() / maxSteps.toFloat()).coerceIn(0.06f, 1f)

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Небольшая цифра шагов над столбиком, если больше 0
                        if (steps > 0) {
                            Text(
                                text = if (steps >= 1000) String.format(Locale.US, "%.1fk", steps / 1000f) else "$steps",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                        }

                        // Сам столбик
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(68.dp * fraction)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(
                                    if (isToday) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                )
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // Подпись даты снизу
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}