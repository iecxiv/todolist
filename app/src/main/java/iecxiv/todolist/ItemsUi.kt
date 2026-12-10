package iecxiv.todolist

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

fun flatten(data: List<Item>): List<Item> {
    val ids = data.map { it.id }.toSet()
    val tops = data.filter { it.parent.isEmpty() || it.parent !in ids }
    val kids = data.filter { it.parent.isNotEmpty() && it.parent in ids }.groupBy { it.parent }
    return tops.flatMap { listOf(it) + (kids[it.id] ?: emptyList()) }
}

@Composable
fun ItemList(vm: MainVM, listId: String, data: List<Item>, hideChecked: Boolean = false) {
    val ctx = LocalContext.current
    val visible = remember(data, hideChecked) {
        if (!hideChecked) data else {
            val kids = data.groupBy { it.parent }
            data.filter { !(it.checked && kids[it.id].orEmpty().all { k -> k.checked }) }
        }
    }
    val flat = remember(visible) { flatten(visible) }
    val ids = remember(flat) { flat.map { it.id }.toSet() }
    val kidsOf = remember(flat) { flat.filter { it.parent in ids }.groupBy { it.parent } }
    // Collapsed state is local to this device (never synced with the server).
    var collapsed by remember { mutableStateOf(CollapsedPref.get(ctx)) }
    fun setCollapsed(id: String, value: Boolean) {
        collapsed = if (value) collapsed + id else collapsed - id
        CollapsedPref.set(ctx, collapsed)
    }
    val shown = remember(flat, collapsed, ids) {
        flat.filter { !(it.parent in ids && it.parent in collapsed) }
    }
    val shownNow by rememberUpdatedState(shown)
    var editing by remember { mutableStateOf<Item?>(null) }
    var addingChildTo by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    val ls = rememberLazyListState()
    val rs = rememberReorderableLazyListState(ls) { from, to ->
        val f = shownNow.getOrNull(from.index)
        val t = shownNow.getOrNull(to.index)
        if (f != null && t != null) vm.moveItemTo(listId, f.id, t.id)
    }

    if (flat.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Text(
                if (data.isEmpty()) stringResource(R.string.empty_list)
                else stringResource(R.string.all_checked) + "\n" +
                    ctx.resources.getQuantityString(R.plurals.hidden_items, data.size, data.size),
                color = MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
    LazyColumn(
        state = ls,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(shown, key = { it.id }) { item ->
            val isChild = item.parent in ids
            val kids = kidsOf[item.id].orEmpty()
            val isCollapsed = item.id in collapsed
            ReorderableItem(rs, key = item.id) { dragging ->
                val elev by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "elev")
                Surface(
                    modifier = Modifier.padding(start = if (isChild) 28.dp else 0.dp),
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = elev,
                    color = if (dragging) MaterialTheme.colorScheme.surfaceVariant
                    else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = item.checked, onCheckedChange = { vm.toggle(item.id) })
                        Text(
                            item.text,
                            modifier = Modifier.weight(1f).clickable { editing = item }
                                .padding(vertical = if (isChild) 10.dp else 14.dp),
                            style = if (isChild) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) MaterialTheme.colorScheme.outline
                            else MaterialTheme.colorScheme.onSurface
                        )
                        if (kids.isNotEmpty()) {
                            Text("${kids.count { it.checked }}/${kids.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline)
                            IconButton(onClick = { setCollapsed(item.id, !isCollapsed) }) {
                                Icon(
                                    if (isCollapsed) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
                                    stringResource(if (isCollapsed) R.string.expand else R.string.collapse),
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                        IconButton(onClick = { deleting = item }) {
                            Icon(Icons.Default.Close, stringResource(R.string.remove), tint = MaterialTheme.colorScheme.outline)
                        }
                        Box(
                            with(this@ReorderableItem) { Modifier.draggableHandle() }.size(44.dp),
                            Alignment.Center
                        ) { Icon(Icons.Default.DragHandle, stringResource(R.string.move), tint = MaterialTheme.colorScheme.outline) }
                    }
                }
            }
        }
    }

    editing?.let { e ->
        val isChild = e.parent in ids
        val hasKids = kidsOf[e.id].orEmpty().isNotEmpty()
        val prevTop = flat.takeWhile { it.id != e.id }.lastOrNull { it.parent !in ids }
        ItemDialog(
            item = e, isChild = isChild,
            canIndent = !isChild && !hasKids && prevTop != null,
            onSave = { vm.editItem(e.id, it); editing = null },
            onAddChild = { addingChildTo = e; editing = null },
            onIndent = { vm.indent(e.id); editing = null },
            onUnindent = { vm.unindent(e.id); editing = null },
            onDismiss = { editing = null }
        )
    }
    addingChildTo?.let { p ->
        NameDialog(stringResource(R.string.subitem_of, p.text), "", {
            vm.addChild(p.id, it)
            if (p.id in collapsed) setCollapsed(p.id, false)
            addingChildTo = null
        }) { addingChildTo = null }
    }
    deleting?.let { d ->
        val hasKids = data.any { it.parent == d.id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_item_title, d.text)) },
            text = { Text(stringResource(if (hasKids) R.string.delete_item_msg_kids else R.string.delete_item_msg)) },
            confirmButton = { TextButton(onClick = { vm.deleteItem(d.id); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun ItemDialog(
    item: Item, isChild: Boolean, canIndent: Boolean,
    onSave: (String) -> Unit, onAddChild: () -> Unit,
    onIndent: () -> Unit, onUnindent: () -> Unit, onDismiss: () -> Unit
) {
    var t by remember { mutableStateOf(item.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_item)) },
        text = {
            Column {
                OutlinedTextField(t, { t = it }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                Spacer(Modifier.height(8.dp))
                if (!isChild) TextButton(onClick = onAddChild) { Text(stringResource(R.string.add_subitem)) }
                if (canIndent) TextButton(onClick = onIndent) { Text(stringResource(R.string.indent)) }
                if (isChild) TextButton(onClick = onUnindent) { Text(stringResource(R.string.unindent)) }
            }
        },
        confirmButton = { TextButton(onClick = { if (t.isNotBlank()) onSave(t.trim()) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
