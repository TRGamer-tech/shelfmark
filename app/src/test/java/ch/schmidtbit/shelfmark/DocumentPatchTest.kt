package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.share.DocumentPatch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** What changed between two documents, and the document that comes out of it. */
class DocumentPatchTest {
    private val lists = setOf("books", "quotes", "links")
    private fun tree(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun onlyWhatDiffersIsSaid() {
        val before = tree("""{"books":[{"id":1,"title":"Emma"},{"id":2,"title":"Dune"},{"id":3,"title":"Momo"}],"quotes":[{"id":9,"text":"a"}],"links":[{"bookId":1,"shelfId":7}],"prefs":{"theme":"paper"}}""")
        val after = tree("""{"books":[{"id":2,"title":"Dune","rating":5},{"id":3,"title":"Momo"},{"id":4,"title":"Ronja"}],"links":[],"prefs":{"theme":"night"}}""")
        val patch = DocumentPatch.between(before, after, lists)!!
        assertEquals(tree("""{"books":[{"id":2,"title":"Dune","rating":5},{"id":4,"title":"Ronja"}]}"""), patch.set)
        // A list that was left out because nothing is in it has nothing in it.
        assertEquals(tree("""{"books":[1],"quotes":[9]}"""), patch.gone)
        // Links have no number of their own, and settings are no list: they are said as a whole.
        assertEquals(tree("""{"links":[],"prefs":{"theme":"night"}}"""), patch.rest)
        assertEquals(after, JsonObject(patch.on(before) - "quotes"))
        assertEquals(mapOf("books" to 3), DocumentPatch.holds(patch.on(before), lists))
        // Nothing differs: nothing is said.
        val same = DocumentPatch.between(before, before, lists)!!
        assertTrue(same.set.isEmpty() && same.gone.isEmpty() && same.rest.isEmpty())
    }

    @Test fun whatAnotherVersionPutThereIsLeftAlone() {
        val before = tree("""{"books":[{"id":1}],"dreams":[{"id":1}],"format":1}""")
        val patch = DocumentPatch.between(before, tree("""{"books":[{"id":1},{"id":2}]}"""), lists)!!
        assertEquals(tree("""{"books":[{"id":1},{"id":2}],"dreams":[{"id":1}],"format":1}"""), patch.on(before))
        assertEquals(mapOf("books" to 2), DocumentPatch.holds(patch.on(before), lists))
        // A list of ours that holds something without a number is said as a whole, and one that is gone altogether cannot be said.
        assertEquals(tree("""{"books":[{"title":"x"}]}"""), DocumentPatch.between(before, tree("""{"books":[{"title":"x"}]}"""), lists)!!.rest)
        assertNull(DocumentPatch.between(tree("""{"links":[{"bookId":1}]}"""), tree("{}"), lists))
    }

    @Test fun aHundredChangesInARowComeToTheSameDocument() {
        val chance = Random(7)
        fun entry(id: Int) = buildJsonObject { put("id", id); put("n", chance.nextInt(4)) }
        fun next(document: JsonObject) = JsonObject(
            lists.take(2).associateWith { name ->
                val kept = (document[name] as? JsonArray).orEmpty().filter { chance.nextInt(12) > 0 }.map { if (chance.nextInt(6) == 0) entry((it.jsonObject.getValue("id") as JsonPrimitive).content.toInt()) else it }
                val known = kept.mapTo(HashSet()) { (it.jsonObject.getValue("id") as JsonPrimitive).content.toInt() }
                JsonArray(kept + (1..60).filter { it !in known && chance.nextInt(20) == 0 }.map(::entry))
            } + ("exportedAt" to JsonPrimitive(chance.nextInt())),
        )
        var here = tree("""{"books":[],"quotes":[]}""")
        var there = here
        repeat(100) {
            val fresh = next(here)
            there = DocumentPatch.between(here, fresh, lists)!!.on(there)
            here = fresh
            fun JsonObject.sorted() = mapValues { (_, value) -> (value as? JsonArray)?.sortedBy { (it.jsonObject.getValue("id") as JsonPrimitive).content.toInt() } ?: value }
            assertEquals(here.sorted(), there.sorted())
        }
    }

    @Test fun theSignThatNoDatabaseKeepsIsLeftOut() {
        fun sent(text: String) = Json.parseToJsonElement(ServerApi.withoutNul(buildJsonObject { put("t", text) }.toString())).jsonObject.getValue("t")
        assertEquals(JsonPrimitive("ab"), sent("a\u0000b"))
        assertEquals(JsonPrimitive("\\b"), sent("\\\u0000b"))
        assertEquals(JsonPrimitive(""), sent("\u0000\u0000"))
        // Somebody who writes about it means it.
        assertEquals(JsonPrimitive("\\u0000"), sent("\\u0000"))
        assertEquals(JsonPrimitive("a\\\\u0000"), sent("a\\\\u0000"))
    }
}
