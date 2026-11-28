package com.example.myapplication

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun SavedRecordsScreen() {
    val context = LocalContext.current
    var savedList by remember { mutableStateOf(StepStorage.getSavedRecords(context)) }

    var selectedDetailRecord by remember { mutableStateOf<DayRecord?>(null) }
    var recordToDelete by remember { mutableStateOf<DayRecord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Сохранённые",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${savedList.size} / ${StepStorage.MAX_SAVED_RECORDS}",
                style = MaterialTheme.typography.titleMedium,
                color = if (savedList.size >= StepStorage.MAX_SAVED_RECORDS) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "Максимум ${StepStorage.MAX_SAVED_RECORDS} записей. При добавлении 11-й самая старая (верхняя) затирается.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (savedList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Нет сохранённых результатов.\nСохранить день можно на вкладке «История» или на главном экране.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(savedList, key = { it.id }) { record ->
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = StepStorage.formatDateForUi(record.dateKey),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (record.note.isNotBlank()) {
                                    Text(
                                        text = record.note,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                val kmText = if (record.stepLengthCm > 0) {
                                    " • " + String.format(Locale.getDefault(), "%.2f км", record.distanceKm)
                                } else ""
                                Text(
                                    text = "${record.steps} шагов$kmText",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            IconButton(onClick = { recordToDelete = record }) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = "Удалить запись",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Попап детального просмотра сохранённой записи
    selectedDetailRecord?.let { record ->
        RecordDetailsDialog(
            record = record,
            title = "Сохранённый результат",
            onDismiss = { selectedDetailRecord = null }
        )
    }

    // Диалог подтверждения удаления
    recordToDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { recordToDelete = null },
            title = { Text("Удаление записи") },
            text = {
                Text("Точно хотите удалить результат за ${StepStorage.formatDateForUi(record.dateKey)} (${record.steps} шагов)?")
            },
            confirmButton = {
                TextButton(onClick = {
                    StepStorage.deleteSavedRecord(context, record.id)
                    savedList = StepStorage.getSavedRecords(context)
                    recordToDelete = null
                }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { recordToDelete = null }) {
                    Text("Отмена")
                }
            }
        )
    }
}

// Общий попап детальной информации (используется и в Истории, и в Сохранённых)
@Composable
fun RecordDetailsDialog(
    record: DayRecord,
    title: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Дата: ${StepStorage.formatDateForUi(record.dateKey)}",
                    style = MaterialTheme.typography.bodyLarge
                )
                if (record.note.isNotBlank()) {
                    Text(
                        text = "Заметка: ${record.note}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "Пройдено шагов: ${record.steps}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (record.stepLengthCm > 0) {
                    Text(
                        text = "Расстояние: ${String.format(Locale.getDefault(), "%.2f км", record.distanceKm)}",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "Длина шага при расчёте: ${record.stepLengthCm} см",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Расстояние не рассчитано (не указана длина шага)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}

// Общий попап сохранения результата с предупреждением о лимите 10 записей
@Composable
fun SaveRecordDialog(
    record: DayRecord,
    savedCount: Int,
    initialNote: String = "",
    onDismiss: () -> Unit,
    onConfirmSave: (note: String) -> Unit
) {
    var noteInput by remember { mutableStateOf(initialNote) }
    val isFull = savedCount >= StepStorage.MAX_SAVED_RECORDS

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить результат") },
        text = {
            Column {
                Text(
                    text = "Дата: ${StepStorage.formatDateForUi(record.dateKey)} (${record.steps} шагов)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = if (isFull) {
                        "Внимание: уже сохранено максимум (${StepStorage.MAX_SAVED_RECORDS} из ${StepStorage.MAX_SAVED_RECORDS}). При сохранении самая первая (старая) запись будет автоматически удалена! Если она важна, сначала освободите место во вкладке «Сохранённые»."
                    } else {
                        "Занято мест: $savedCount из ${StepStorage.MAX_SAVED_RECORDS}."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFull) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { if (it.length <= 40) noteInput = it },
                    singleLine = true,
                    label = { Text("Заметка (необязательно)") },
                    placeholder = { Text("Например, прогулка в парке") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirmSave(noteInput) }) {
                Text(if (isFull) "Перезаписать и сохранить" else "Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}