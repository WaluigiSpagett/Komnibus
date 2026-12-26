package app.komnibus.feature.reader.notes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.komnibus.core.model.InkPoint
import app.komnibus.core.model.InkStroke
import app.komnibus.core.model.NoteColorPalette
import app.komnibus.core.model.NoteReactions
import app.komnibus.core.model.NoteThread
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateStickyNoteSheet(
    pageNumber: Int,
    authorName: String,
    authorColorHex: Long,
    onDismiss: () -> Unit,
    onSave: (body: String, inkStrokes: List<InkStroke>) -> Unit,
) {
    var body by remember { mutableStateOf("") }
    var isDoodleMode by remember { mutableStateOf(false) }
    var inkColorHex by remember { mutableLongStateOf(authorColorHex) }
    val strokes = remember { mutableStateListOf<InkStroke>() }
    var activePoints by remember { mutableStateOf<List<InkPoint>>(emptyList()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(authorColorHex)),
                )
                Text(
                    text = "Drop Sticky Note • Page $pageNumber",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            // Separate 'Text' vs 'Doodle' sticky note type selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.FilterChip(
                    selected = !isDoodleMode,
                    onClick = { isDoodleMode = false },
                    label = { Text("Text Note") },
                    modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.FilterChip(
                    selected = isDoodleMode,
                    onClick = { isDoodleMode = true },
                    label = { Text("Handwritten Doodle") },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "Posting as $authorName. Saved locally in Komnibus — never modifies the comic file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isDoodleMode) {
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Write your note or reaction") },
                    placeholder = { Text("Look at the expression in the background…") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                // Ink color row + Undo/Clear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        (NoteColorPalette.all.map { it.second } + 0xFF14181FL).distinct().take(6).forEach { hex ->
                            Box(
                                modifier = Modifier
                                    .size(if (hex == inkColorHex) 26.dp else 20.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(
                                        width = if (hex == inkColorHex) 2.5.dp else 1.dp,
                                        color = if (hex == inkColorHex) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.6f),
                                        shape = CircleShape,
                                    )
                                    .clickable { inkColorHex = hex },
                            )
                        }
                    }
                    Row {
                        IconButton(enabled = strokes.isNotEmpty(), onClick = { strokes.removeLastOrNull() }) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo stroke")
                        }
                        IconButton(enabled = strokes.isNotEmpty(), onClick = { strokes.clear() }) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear doodle")
                        }
                    }
                }
                // Drawing canvas (normalized 0f..1f InkPoints)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFDFBF0))
                        .border(1.5.dp, Color(authorColorHex).copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .pointerInput(inkColorHex) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    activePoints = listOf(InkPoint((start.x / w).coerceIn(0f, 1f), (start.y / h).coerceIn(0f, 1f)))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val pt = InkPoint((change.position.x / w).coerceIn(0f, 1f), (change.position.y / h).coerceIn(0f, 1f))
                                    activePoints = activePoints + pt
                                },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) {
                                        strokes.add(InkStroke(points = activePoints, colorHex = inkColorHex))
                                        activePoints = emptyList()
                                    }
                                },
                                onDragCancel = { activePoints = emptyList() },
                            )
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(170.dp)) {
                        val allStrokes = if (activePoints.isNotEmpty()) {
                            strokes + InkStroke(activePoints, inkColorHex)
                        } else {
                            strokes
                        }
                        allStrokes.forEach { stroke ->
                            if (stroke.points.size >= 2) {
                                val path = Path().apply {
                                    moveTo(stroke.points.first().x * size.width, stroke.points.first().y * size.height)
                                    stroke.points.drop(1).forEach { pt ->
                                        lineTo(pt.x * size.width, pt.y * size.height)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = Color(stroke.colorHex),
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                )
                            }
                        }
                    }
                    if (strokes.isEmpty() && activePoints.isEmpty()) {
                        Text(
                            text = "Draw with your finger or stylus…",
                            color = Color(0xFF64748B),
                            fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.width(8.dp))
                val canSave = if (isDoodleMode) strokes.isNotEmpty() else body.isNotBlank()
                Button(
                    enabled = canSave,
                    onClick = {
                        if (isDoodleMode) {
                            onSave("[Doodle]", strokes.toList())
                        } else {
                            onSave(body.trim(), emptyList())
                        }
                    },
                ) {
                    Text(if (isDoodleMode) "Pin Doodle" else "Pin Sticky")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteThreadSheet(
    thread: NoteThread,
    myAuthorId: String,
    currentPageOffset: Int,
    syncStatusText: String?,
    onDismiss: () -> Unit,
    onEditNote: (noteId: String, newBody: String) -> Unit,
    onDeleteNote: (noteId: String) -> Unit,
    onAddReply: (noteId: String, body: String) -> Unit,
    onDeleteReply: (replyId: String) -> Unit,
    onToggleReaction: (noteId: String, emoji: String) -> Unit,
    onAdjustPageOffset: (delta: Int) -> Unit,
) {
    val note = thread.note
    val isMine = note.authorId == myAuthorId
    val accent = Color(note.authorColorHex)
    var replyText by remember { mutableStateOf("") }
    var isEditing by remember { mutableStateOf(false) }
    var editBody by remember(note.body) { mutableStateOf(note.body) }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = note.authorName.firstOrNull()?.uppercase() ?: "R",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                        )
                    }
                    Column {
                        Text(
                            text = note.authorName.ifBlank { "Reader" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            text = "Page ${note.pageIndex + 1} • ${fmt.format(Date(note.updatedAtEpochMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (isMine && !isEditing) {
                    Row {
                        IconButton(onClick = { isEditing = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit note")
                        }
                        IconButton(onClick = {
                            onDeleteNote(note.id)
                            onDismiss()
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete note", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Original note body / inline editor
            if (isEditing) {
                OutlinedTextField(
                    value = editBody,
                    onValueChange = { editBody = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = {
                        isEditing = false
                        editBody = note.body
                    }) { Text("Cancel") }
                    Button(
                        enabled = editBody.isNotBlank(),
                        onClick = {
                            onEditNote(note.id, editBody.trim())
                            isEditing = false
                        },
                    ) { Text("Save") }
                }
            } else {
                Surface(
                    color = accent.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (note.inkStrokes.isNotEmpty()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .padding(10.dp),
                        ) {
                            note.inkStrokes.forEach { stroke ->
                                if (stroke.points.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(stroke.points.first().x * size.width, stroke.points.first().y * size.height)
                                        stroke.points.drop(1).forEach { pt ->
                                            lineTo(pt.x * size.width, pt.y * size.height)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color(stroke.colorHex),
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = note.body,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            // 1-tap Emoji Reaction Bar
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NoteReactions.defaultEmojis.forEach { emoji ->
                    val matching = thread.reactions.filter { !it.removed && it.emoji == emoji }
                    val iReacted = matching.any { it.authorId == myAuthorId }
                    Surface(
                        color = if (iReacted) accent.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(20.dp),
                        border = if (iReacted) BorderStroke(1.5.dp, accent) else null,
                        modifier = Modifier.clickable { onToggleReaction(note.id, emoji) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(emoji, fontSize = 15.sp)
                            if (matching.isNotEmpty()) {
                                Text(
                                    text = matching.size.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Two-way Reply Thread
            Text(
                text = "Replies (${thread.replies.size})",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            if (thread.replies.isEmpty()) {
                Text(
                    text = "No replies yet — start the conversation below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    thread.replies.forEach { reply ->
                        val rAccent = Color(reply.authorColorHex)
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(rAccent),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${reply.authorName} • ${fmt.format(Date(reply.createdAtEpochMs))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = reply.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                if (reply.authorId == myAuthorId) {
                                    IconButton(
                                        onClick = { onDeleteReply(reply.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Delete reply",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Reply composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("Write a reply…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = replyText.isNotBlank(),
                    onClick = {
                        onAddReply(note.id, replyText.trim())
                        replyText = ""
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send reply",
                        tint = if (replyText.isNotBlank()) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider()

            // Page alignment offset nudge for mixed editions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Align Note Pages",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (currentPageOffset == 0) "Exact match (offset 0)" else "Shifted by ${if (currentPageOffset > 0) "+$currentPageOffset" else currentPageOffset} page(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { onAdjustPageOffset(-1) },
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Shift -1", modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = { onAdjustPageOffset(1) },
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Shift +1", modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (!syncStatusText.isNullOrBlank()) {
                Text(
                    text = syncStatusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
