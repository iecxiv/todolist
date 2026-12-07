package iecxiv.todolist

import org.json.JSONArray
import org.json.JSONObject

data class ShopList(val id: String, val name: String, val pos: Int, val upd: Long, val del: Boolean = false)

data class Item(
    val id: String, val list: String, val text: String,
    val checked: Boolean, val pos: Int, val upd: Long, val del: Boolean = false,
    val parent: String = ""
)

data class Doc(val lists: List<ShopList>, val items: List<Item>) {
    fun activeLists() = lists.filter { !it.del }.sortedBy { it.pos }
    fun itemsOf(listId: String) = items.filter { it.list == listId && !it.del }.sortedBy { it.pos }

    fun toJson(): JSONObject = JSONObject().apply {
        put("lists", JSONArray().apply {
            lists.forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("pos", it.pos)
                    .put("upd", it.upd).put("del", it.del))
            }
        })
        put("items", JSONArray().apply {
            items.forEach {
                put(JSONObject().put("id", it.id).put("list", it.list).put("text", it.text)
                    .put("checked", it.checked).put("pos", it.pos).put("upd", it.upd).put("del", it.del)
                    .put("parent", it.parent))
            }
        })
    }

    companion object {
        fun empty() = Doc(emptyList(), emptyList())

        fun fromJson(o: JSONObject): Doc {
            val ls = o.optJSONArray("lists") ?: JSONArray()
            val its = o.optJSONArray("items") ?: JSONArray()
            return Doc(
                (0 until ls.length()).map {
                    val x = ls.getJSONObject(it)
                    ShopList(x.getString("id"), x.optString("name", "Lista"), x.optInt("pos"),
                        x.optLong("upd"), x.optBoolean("del"))
                },
                (0 until its.length()).map {
                    val x = its.getJSONObject(it)
                    Item(x.getString("id"), x.getString("list"), x.optString("text"),
                        x.optBoolean("checked"), x.optInt("pos"), x.optLong("upd"), x.optBoolean("del"),
                        x.optString("parent", ""))
                }
            )
        }
    }
}

private fun <T> mergeBy(a: List<T>, b: List<T>, id: (T) -> String, upd: (T) -> Long): List<T> {
    val m = LinkedHashMap<String, T>()
    a.forEach { m[id(it)] = it }
    b.forEach { val o = m[id(it)]; if (o == null || upd(it) > upd(o)) m[id(it)] = it }
    return m.values.toList()
}

fun merge(a: Doc, b: Doc) = Doc(
    mergeBy(a.lists, b.lists, { it.id }, { it.upd }),
    mergeBy(a.items, b.items, { it.id }, { it.upd })
)
