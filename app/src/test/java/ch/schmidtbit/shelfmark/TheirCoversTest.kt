package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.share.TheirCovers
import ch.schmidtbit.shelfmark.data.share.picture
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which pictures of other people's books are fetched, and which are drawn. The website is held against the same addresses (web/test/theirCovers.test.ts). */
class TheirCoversTest {
    private val cases = Json.parseToJsonElement(File("../web/test/fixtures/their-covers.json").readText()).jsonObject
    private val server = cases.getValue("server").jsonPrimitive.content

    private fun addresses(key: String) = cases.getValue(key).jsonArray.map { it.jsonPrimitive.content }

    @Test fun honestCoversOfFriendsAreShown() {
        for (address in addresses("shown")) assertEquals(address, address.trim(), TheirCovers.of(address, server))
    }

    @Test fun anyOtherAddressWouldTellAFriendWhoLooks() {
        for (address in addresses("drawn")) assertEquals(address, "", TheirCovers.of(address, server))
        // An app without a server has no storage either.
        assertEquals("", TheirCovers.of(addresses("shown").first { it.startsWith(server) }, ""))
    }

    @Test fun aBookOfAFriendHasThePictureOrNone() {
        val book = FriendBook(friendId = "ben", remoteId = 1, title = "Dune", coverUrl = "https://covers.openlibrary.org/b/id/1-L.jpg")
        assertEquals(book.coverUrl, book.picture)
        assertNull(book.copy(coverUrl = "https://example.org/pixel.png").picture)
        assertNull(book.copy(coverUrl = "").picture)
    }
}
