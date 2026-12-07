package iecxiv.todolist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

enum class SyncStatus { OFF, SYNCING, OK, ERROR }
data class SyncState(val status: SyncStatus, val msg: String = "")

private fun normalizeDoc(d: Doc, defaultName: String): Doc =
    if (d.activeLists().isNotEmpty()) d
    else d.copy(lists = d.lists.filter { it.id != "main" } +
            ShopList("main", defaultName, 0, System.currentTimeMillis()))

class MainVM(app: Application) : AndroidViewModel(app) {
    private val defaultName = app.getString(R.string.default_list_name)
    private fun normalize(d: Doc) = normalizeDoc(d, defaultName)
    private val store = Store(app)
    val doc = MutableStateFlow(normalize(store.loadDoc()))
    val conn = MutableStateFlow(store.loadConn())
    val selected = MutableStateFlow(store.lastList)
    val sync = MutableStateFlow(SyncState(SyncStatus.OFF))
    private val mutex = Mutex()
    private var job: Job? = null

    private fun now() = System.currentTimeMillis()
    private fun uid() = UUID.randomUUID().toString()

    private fun mutate(f: (Doc) -> Doc) {
        doc.update { normalize(f(it)) }
        store.saveDoc(doc.value)
        schedule()
    }

    private fun schedule() {
        job?.cancel()
        job = viewModelScope.launch { delay(500); syncNow() }
    }

    fun select(id: String) { selected.value = id; store.lastList = id }

    suspend fun syncNow() {
        val c = conn.value
        if (c.url.isBlank()) { sync.value = SyncState(SyncStatus.OFF); return }
        mutex.withLock {
            sync.value = SyncState(SyncStatus.SYNCING)
            try {
                val sent = doc.value
                val r = withContext(Dispatchers.IO) { Api.sync(c, sent) }
                doc.update { normalize(merge(it, r)) }
                store.saveDoc(doc.value)
                sync.value = SyncState(SyncStatus.OK)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sync.value = SyncState(SyncStatus.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    suspend fun test(c: Conn): String? = try {
        val r = withContext(Dispatchers.IO) { Api.sync(c, doc.value) }
        doc.update { normalize(merge(it, r)) }
        store.saveDoc(doc.value)
        null
    } catch (e: Exception) { e.message ?: e.javaClass.simpleName }

    fun saveConn(c: Conn) {
        conn.value = c
        store.saveConn(c)
        schedule()
    }

    // ---- Lists (tabs)
    fun addList(name: String) {
        val id = uid()
        mutate { d ->
            val pos = (d.activeLists().maxOfOrNull { it.pos } ?: -1) + 1
            d.copy(lists = d.lists + ShopList(id, name, pos, now()))
        }
        select(id)
    }

    fun renameList(id: String, name: String) = mutate { d ->
        d.copy(lists = d.lists.map { if (it.id == id) it.copy(name = name, upd = now()) else it })
    }

    fun deleteList(id: String) = mutate { d ->
        if (d.activeLists().size <= 1) return@mutate d
        val t = now()
        d.copy(
            lists = d.lists.map { if (it.id == id) it.copy(del = true, upd = t) else it },
            items = d.items.map { if (it.list == id && !it.del) it.copy(del = true, upd = t) else it }
        )
    }

    fun moveList(from: Int, to: Int) = mutate { d ->
        val v = d.activeLists().toMutableList()
        if (from !in v.indices || to !in v.indices) return@mutate d
        v.add(to, v.removeAt(from))
        val t = now()
        val upd = v.mapIndexed { i, l -> if (l.pos != i) l.copy(pos = i, upd = t) else l }.associateBy { it.id }
        d.copy(lists = d.lists.map { upd[it.id] ?: it })
    }

    // ---- Items
    fun addItem(listId: String, text: String) = mutate { d ->
        val pos = (d.itemsOf(listId).filter { it.parent.isEmpty() }.maxOfOrNull { it.pos } ?: -1) + 1
        d.copy(items = d.items + Item(uid(), listId, text, false, pos, now()))
    }

    fun addChild(parentId: String, text: String) = mutate { d ->
        val p = d.items.firstOrNull { it.id == parentId && !it.del } ?: return@mutate d
        val pos = (d.itemsOf(p.list).filter { it.parent == parentId }.maxOfOrNull { it.pos } ?: -1) + 1
        d.copy(items = d.items + Item(uid(), p.list, text, false, pos, now(), parent = parentId))
    }

    private fun updItem(id: String, f: (Item) -> Item) = mutate { d ->
        d.copy(items = d.items.map { if (it.id == id) f(it).copy(upd = now()) else it })
    }

    fun toggle(id: String) = mutate { d ->
        val it0 = d.items.firstOrNull { it.id == id } ?: return@mutate d
        val v = !it0.checked
        val t = now()
        d.copy(items = d.items.map {
            if (it.id == id || (it.parent == id && !it.del && it.checked != v)) it.copy(checked = v, upd = t) else it
        })
    }

    fun editItem(id: String, text: String) = updItem(id) { it.copy(text = text) }

    fun deleteItem(id: String) = mutate { d ->
        val t = now()
        d.copy(items = d.items.map { if (it.id == id || it.parent == id) it.copy(del = true, upd = t) else it })
    }

    fun clearChecked(listId: String) = mutate { d ->
        val t = now()
        val gone = d.items.filter { it.list == listId && it.checked && !it.del }.map { it.id }.toSet()
        d.copy(items = d.items.map {
            if (it.list == listId && !it.del && (it.id in gone || it.parent in gone)) it.copy(del = true, upd = t) else it
        })
    }

    fun indent(id: String) = mutate { d ->
        val me = d.items.firstOrNull { it.id == id && !it.del } ?: return@mutate d
        val all = d.itemsOf(me.list)
        val ids = all.map { it.id }.toSet()
        val tops = all.filter { it.parent.isEmpty() || it.parent !in ids }
        val idx = tops.indexOfFirst { it.id == id }
        if (idx <= 0 || all.any { it.parent == id }) return@mutate d
        val prev = tops[idx - 1]
        val pos = (all.filter { it.parent == prev.id }.maxOfOrNull { it.pos } ?: -1) + 1
        d.copy(items = d.items.map { if (it.id == id) it.copy(parent = prev.id, pos = pos, upd = now()) else it })
    }

    fun unindent(id: String) = mutate { d ->
        val me = d.items.firstOrNull { it.id == id && !it.del } ?: return@mutate d
        val all = d.itemsOf(me.list)
        val ids = all.map { it.id }.toSet()
        val tops = all.filter { (it.parent.isEmpty() || it.parent !in ids) && it.id != id }.toMutableList()
        val at = tops.indexOfFirst { it.id == me.parent } + 1
        tops.add(at, me)
        val t = now()
        val upd = tops.mapIndexed { i, it ->
            if (it.id == id) it.copy(parent = "", pos = i, upd = t)
            else if (it.pos != i) it.copy(pos = i, upd = t) else it
        }.associateBy { it.id }
        d.copy(items = d.items.map { upd[it.id] ?: it })
    }

    // Moves `fromId` to the position of `toId`. A top-level item moves with its children;
    // a child only moves among its siblings.
    fun moveItemTo(listId: String, fromId: String, toId: String) = mutate { d ->
        if (fromId == toId) return@mutate d
        val all = d.itemsOf(listId)
        val ids = all.map { it.id }.toSet()
        fun parentOf(i: Item) = if (i.parent in ids) i.parent else ""
        val from = all.firstOrNull { it.id == fromId } ?: return@mutate d
        var to = all.firstOrNull { it.id == toId } ?: return@mutate d
        val fp = parentOf(from)
        val tp = parentOf(to)
        if (fp.isEmpty()) {
            if (tp.isNotEmpty()) to = all.first { it.id == tp }
        } else if (tp != fp) return@mutate d
        if (from.id == to.id) return@mutate d
        val sibs = all.filter { parentOf(it) == fp }.toMutableList()
        val fi = sibs.indexOfFirst { it.id == from.id }
        val ti = sibs.indexOfFirst { it.id == to.id }
        if (fi < 0 || ti < 0) return@mutate d
        sibs.add(ti, sibs.removeAt(fi))
        val t = now()
        val upd = sibs.mapIndexed { i, it -> if (it.pos != i) it.copy(pos = i, upd = t) else it }.associateBy { it.id }
        d.copy(items = d.items.map { upd[it.id] ?: it })
    }
}
