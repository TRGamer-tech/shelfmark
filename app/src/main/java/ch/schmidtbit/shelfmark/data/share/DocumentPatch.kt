package ch.schmidtbit.shelfmark.data.share

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * What differs between two versions of a document: list by list the entries that are new or
 * changed ([set]) and the ids of those that are gone ([gone]), and whatever is no list of entries
 * with an id as a whole ([rest]). A star given is one book in it and not the library. The server
 * puts it together the same way (shelfmark.patched in supabase/schema.sql), so both sides end up
 * with the same document.
 */
class DocumentPatch(val set: JsonObject, val gone: JsonObject, val rest: JsonObject) {

    /** The document this patch was made for, as it is afterwards. An entry stays where it was, new ones come at the end. */
    fun on(document: JsonObject): JsonObject {
        val fields = LinkedHashMap(document)
        for (name in set.keys + gone.keys) {
            val fresh = LinkedHashMap<Long?, JsonElement>()
            (set[name] as? JsonArray).orEmpty().forEach { fresh[idOf(it)] = it }
            val away = (gone[name] as? JsonArray).orEmpty().mapTo(HashSet()) { (it as? JsonPrimitive)?.longOrNull }
            val kept = (document[name] as? JsonArray).orEmpty().filter { idOf(it) !in away }.map { entry -> fresh.remove(idOf(entry)) ?: entry }
            fields[name] = JsonArray(kept + fresh.values)
        }
        fields.putAll(rest)
        return JsonObject(fields)
    }

    companion object {
        /**
         * What has to be said so that whoever has [before] gets [after]. Null when that cannot be said
         * in parts: something is there no longer that is no list. What only [before] has and is none of the
         * [lists] this version knows was put there by another one, and is left as it is.
         */
        fun between(before: JsonObject, after: JsonObject, lists: Set<String>): DocumentPatch? {
            val set = LinkedHashMap<String, JsonElement>()
            val gone = LinkedHashMap<String, JsonElement>()
            val rest = LinkedHashMap<String, JsonElement>()
            for (name in before.keys + after.keys) {
                val was = before[name]
                val now = after[name]
                if (was == now || (now == null && name !in lists)) continue
                // A list without entries may have been left out.
                val old = entries(was)
                val new = entries(now)
                if (old == null || new == null) {
                    rest[name] = now ?: return null
                    continue
                }
                val changed = new.filter { (id, entry) -> old[id] != entry }.values
                val missing = old.keys.filter { it !in new }
                if (changed.isNotEmpty()) set[name] = JsonArray(changed.toList())
                if (missing.isNotEmpty()) gone[name] = JsonArray(missing.map { JsonPrimitive(it) })
            }
            return DocumentPatch(JsonObject(set), JsonObject(gone), JsonObject(rest))
        }

        /** As the server hands one out. Null for what is none. */
        fun read(tree: JsonObject): DocumentPatch? {
            fun part(name: String) = tree[name] as? JsonObject
            return DocumentPatch(part("set") ?: return null, part("gone") ?: return null, part("rest") ?: return null)
        }

        /** How many entries each of the [lists] of a document has. Those without any are not named: one side may write them out and the other leave them out. */
        fun holds(document: JsonObject, lists: Set<String>): Map<String, Int> =
            document.filterKeys { it in lists }.mapNotNull { (name, value) -> (value as? JsonArray)?.size?.takeIf { it > 0 }?.let { name to it } }.toMap()

        /** The entries of a list by their ids, null when it is no list of such entries. */
        private fun entries(list: JsonElement?): Map<Long, JsonElement>? {
            if (list == null) return emptyMap()
            if (list !is JsonArray) return null
            val byId = LinkedHashMap<Long, JsonElement>(list.size * 2)
            for (entry in list) if (byId.put(idOf(entry) ?: return null, entry) != null) return null
            return byId
        }

        private fun idOf(entry: JsonElement): Long? = ((entry as? JsonObject)?.get("id") as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
    }
}
