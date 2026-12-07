@file:OptIn(ExperimentalMaterial3Api::class)

package iecxiv.todolist

import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun App(vm: MainVM) {
    val doc by vm.doc.collectAsState()
    val selected by vm.selected.collectAsState()
    val sync by vm.sync.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val noServer = stringResource(R.string.sync_no_server)

    val lists = doc.activeLists()
    val current = lists.firstOrNull { it.id == selected } ?: lists.first()
    var title by remember { mutableStateOf(TitlePref.get(ctx)) }
    var hideChecked by remember { mutableStateOf(HidePref.get(ctx)) }
    var showAdd by remember { mutableStateOf(false) }
    var showManage by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { updateCtl.autoCheck(ctx) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = {
                        val m = if (sync.status == SyncStatus.OFF) noServer else sync.msg
                        if (m.isNotEmpty()) Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()
                        scope.launch { vm.syncNow() }
                    }) {
                        when (sync.status) {
                            SyncStatus.OK -> Icon(Icons.Default.CloudDone, stringResource(R.string.sync_ok), tint = MaterialTheme.colorScheme.primary)
                            SyncStatus.SYNCING -> Icon(Icons.Default.Sync, stringResource(R.string.sync_syncing))
                            SyncStatus.ERROR -> Icon(Icons.Default.CloudOff, stringResource(R.string.sync_error), tint = MaterialTheme.colorScheme.error)
                            SyncStatus.OFF -> Icon(Icons.Default.CloudOff, stringResource(R.string.sync_off))
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.menu)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_manage_tabs)) },
                                leadingIcon = { Icon(Icons.Default.Tab, null) },
                                onClick = { menu = false; showManage = true })
                            DropdownMenuItem(
                                text = { Text(stringResource(if (hideChecked) R.string.menu_show_checked else R.string.menu_hide_checked)) },
                                leadingIcon = { Icon(if (hideChecked) Icons.Default.Visibility else Icons.Default.VisibilityOff, null) },
                                onClick = { menu = false; hideChecked = !hideChecked; HidePref.set(ctx, hideChecked) }
                            )
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_clear_checked)) },
                                leadingIcon = { Icon(Icons.Default.DoneAll, null) },
                                onClick = { menu = false; vm.clearChecked(current.id) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.menu_settings)) },
                                leadingIcon = { Icon(Icons.Default.Settings, null) },
                                onClick = { menu = false; showSettings = true })
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, stringResource(R.string.add)) }
        }
    ) { pad ->
        Column(Modifier.padding(pad)) {
            TabsBar(lists, current.id) { vm.select(it) }
            HorizontalDivider()
            ItemList(vm, current.id, doc.itemsOf(current.id), hideChecked)
        }
    }

    UpdateDialog()

    if (showAdd) AddSheet(onDismiss = { showAdd = false }, listName = current.name) { vm.addItem(current.id, it) }
    if (showManage) ManageDialog(vm, lists) { showManage = false }
    if (showSettings) SettingsDialog(vm, title, { TitlePref.set(ctx, it); title = TitlePref.get(ctx) }) { showSettings = false }
}

@Composable
fun TabsBar(lists: List<ShopList>, currentId: String, onSelect: (String) -> Unit) {
    val scroll = rememberScrollState()
    val pos = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val primary = MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val viewport = constraints.maxWidth.toFloat()
        val cur = pos[currentId]
        LaunchedEffect(currentId, cur) {
            cur?.let { scroll.animateScrollTo((it.first + it.second / 2 - viewport / 2).toInt().coerceAtLeast(0)) }
        }
        Row(
            Modifier.widthIn(min = maxWidth).horizontalScroll(scroll),
            horizontalArrangement = Arrangement.Center
        ) {
            lists.forEach { l ->
                val sel = l.id == currentId
                Box(
                    Modifier
                        .onGloballyPositioned { pos[l.id] = it.positionInParent().x to it.size.width.toFloat() }
                        .clickable { onSelect(l.id) }
                        .height(48.dp)
                        .drawBehind {
                            if (sel) drawRect(primary, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx()))
                        }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        l.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AddSheet(onDismiss: () -> Unit, listName: String, onAdd: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        var text by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        fun submit() { if (text.isNotBlank()) { onAdd(text.trim()); text = "" } }
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().imePadding()) {
            Text(stringResource(R.string.add_to_list, listName), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(onClick = { submit() }) { Icon(Icons.Default.Add, stringResource(R.string.add)) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(t, { t = it }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        },
        confirmButton = { TextButton(onClick = { if (t.isNotBlank()) onOk(t.trim()) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun ManageDialog(vm: MainVM, lists: List<ShopList>, onClose: () -> Unit) {
    var renaming by remember { mutableStateOf<ShopList?>(null) }
    var deleting by remember { mutableStateOf<ShopList?>(null) }
    var adding by remember { mutableStateOf(false) }
    val ls = rememberLazyListState()
    val rs = rememberReorderableLazyListState(ls) { from, to -> vm.moveList(from.index, to.index) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding()) {
                TopAppBar(
                    title = { Text(stringResource(R.string.tabs_title)) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                    actions = { IconButton(onClick = { adding = true }) { Icon(Icons.Default.Add, stringResource(R.string.new_tab)) } }
                )
                Text(stringResource(R.string.tabs_hint),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.bodySmall)
                LazyColumn(state = ls, contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(lists, key = { it.id }) { l ->
                        ReorderableItem(rs, key = l.id) { dragging ->
                            val elev by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "e")
                            Surface(shape = RoundedCornerShape(12.dp), shadowElevation = elev,
                                color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(l.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge)
                                    IconButton(onClick = { renaming = l }) { Icon(Icons.Default.Edit, stringResource(R.string.rename)) }
                                    IconButton(onClick = { deleting = l }, enabled = lists.size > 1) {
                                        Icon(Icons.Default.Delete, stringResource(R.string.delete))
                                    }
                                    Box(with(this@ReorderableItem) { Modifier.draggableHandle() }.size(44.dp), Alignment.Center) {
                                        Icon(Icons.Default.DragHandle, stringResource(R.string.move), tint = MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (adding) NameDialog(stringResource(R.string.new_tab), "", { vm.addList(it); adding = false }) { adding = false }
    renaming?.let { l -> NameDialog(stringResource(R.string.rename), l.name, { vm.renameList(l.id, it); renaming = null }) { renaming = null } }
    deleting?.let { l ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_tab_title, l.name)) },
            text = { Text(stringResource(R.string.delete_tab_msg)) },
            confirmButton = { TextButton(onClick = { vm.deleteList(l.id); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun SettingsDialog(vm: MainVM, currentTitle: String, onTitle: (String) -> Unit, onClose: () -> Unit) {
    val c = remember { vm.conn.value }
    var title by remember { mutableStateOf(currentTitle) }
    var url by remember { mutableStateOf(c.url) }
    var mode by remember { mutableStateOf(c.mode) }
    var user by remember { mutableStateOf(c.user) }
    var pass by remember { mutableStateOf(c.pass) }
    val headers = remember { mutableStateListOf(*c.headers.toTypedArray()) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val okText = stringResource(R.string.conn_ok)

    fun draft() = Conn(url.trim(), mode, user, pass, headers.filter { it.first.isNotBlank() })

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().imePadding()) {
                TopAppBar(
                    title = { Text(stringResource(R.string.menu_settings)) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.app_title_label)) })
                    Text(stringResource(R.string.server), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.server_url)) }, placeholder = { Text("http://192.168.1.10:8787") })
                    Text(stringResource(R.string.auth), style = MaterialTheme.typography.titleSmall)
                    val labels = listOf(
                        stringResource(R.string.auth_none),
                        stringResource(R.string.auth_basic),
                        stringResource(R.string.auth_headers)
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        AuthMode.values().forEachIndexed { i, m ->
                            SegmentedButton(selected = mode == m, onClick = { mode = m },
                                shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(labels[i]) }
                        }
                    }
                    when (mode) {
                        AuthMode.NONE -> {}
                        AuthMode.BASIC -> {
                            OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text(stringResource(R.string.username)) })
                            OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text(stringResource(R.string.password)) }, visualTransformation = PasswordVisualTransformation())
                        }
                        AuthMode.HEADERS -> {
                            Text(stringResource(R.string.headers_hint),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            headers.forEachIndexed { i, h ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(h.first, { headers[i] = h.copy(first = it) }, Modifier.weight(1f),
                                        singleLine = true, label = { Text(stringResource(R.string.header_name)) })
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedTextField(h.second, { headers[i] = h.copy(second = it) }, Modifier.weight(1.3f),
                                        singleLine = true, label = { Text(stringResource(R.string.header_value)) })
                                    IconButton(onClick = { headers.removeAt(i) }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                                }
                            }
                            TextButton(onClick = { headers.add("" to "") }) {
                                Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.add_header))
                            }
                        }
                    }
                    result?.let { (ok, msg) ->
                        Text(if (ok) "✔ $msg" else "✘ $msg",
                            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                    UpdateSettings()
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            testing = true; result = null
                            scope.launch {
                                val err = vm.test(draft())
                                result = if (err == null) true to okText else false to err
                                testing = false
                            }
                        },
                        enabled = url.isNotBlank() && !testing, modifier = Modifier.weight(1f)
                    ) { Text(stringResource(if (testing) R.string.testing else R.string.test)) }
                    Button(onClick = { onTitle(title); vm.saveConn(draft()); onClose() }, Modifier.weight(1f)) { Text(stringResource(R.string.save)) }
                }
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.version, appVersion(ctx)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline)
                    TextButton(onClick = { uriHandler.openUri("https://github.com/iecxiv/todolist") }) {
                        Text("github.com/iecxiv/todolist")
                    }
                }
            }
        }
    }
}
