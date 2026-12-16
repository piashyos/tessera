package app.tessera.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShareSuggestionsTest {
    private fun contact(
        uid: String,
        name: String,
        email: String,
        sharedAt: Long = 1L,
    ) = ShareContact(UserId(uid), name, email, null, sharedAt)

    private val bob = contact("bob", "Bob Lee", "bob.lee@example.com")
    private val ivan = contact("ivan", "Иван Петров", "ivan.petrov@example.com")
    private val ann = contact("ann", "Ann Park", "ann@example.com")
    private val max = contact("max", "Max", "max_power@example.com")
    private val oleg = contact("oleg", "Олег", "oleg-ivanov@example.com")
    private val zoe = contact("zoe", "Zoe", "zoe+work@example.com")
    private val everyone = listOf(bob, ivan, ann, max, oleg, zoe)

    private fun uidsFor(input: String, candidates: List<ShareContact> = everyone) =
        shareSuggestions(candidates, input).map { it.uid.value }

    @Test
    fun `R7 empty or whitespace input suggests nobody`() {
        assertTrue(shareSuggestions(everyone, "").isEmpty())
        assertTrue(shareSuggestions(everyone, "  ").isEmpty())
        assertTrue(shareSuggestions(everyone, "\t ").isEmpty())
    }

    @Test
    fun `R8 matches by start of email, email part, name and name word`() {
        assertEquals(listOf("bob"), uidsFor("BOB"))
        assertEquals(listOf("bob"), uidsFor("lee"))
        assertEquals(listOf("bob"), uidsFor("bob l"))
        assertEquals(listOf("ivan"), uidsFor("пет"))
        assertEquals(listOf("ivan"), uidsFor("ПЕТРОВ"))
        assertEquals(listOf("ann"), uidsFor("ann@ex"))
        assertEquals(listOf("ivan"), uidsFor("petrov"))
        assertEquals(listOf("max"), uidsFor("power"))
        assertEquals(listOf("oleg"), uidsFor("ivanov"))
        assertEquals(listOf("zoe"), uidsFor("work"))
    }

    @Test
    fun `R8 does not match the middle of a word or the domain`() {
        assertTrue(uidsFor("ob").isEmpty())
        assertTrue(uidsFor("example").isEmpty())
    }

    @Test
    fun `R8 matches cyrillic name in any case`() {
        assertEquals(listOf("ivan"), uidsFor("иван"))
        assertEquals(listOf("oleg"), uidsFor("ОЛЕГ"))
    }

    private val compoundNames = listOf(
        contact("anna", "Anna-Maria Lopez", "al@x.com"),
        contact("kuzma", "Кузьма Петров-Водкин", "kp@x.com"),
        contact("conan", "Conan O'Brien", "co@x.com"),
        contact("pat", "Pat O\u2019Brien", "po@x.com"),
        contact("js", "J.Smith", "js@x.com"),
    )

    @Test
    fun `R31 matches the second part of a hyphenated name`() {
        assertEquals(listOf("anna"), uidsFor("maria", compoundNames))
        assertEquals(listOf("kuzma"), uidsFor("водкин", compoundNames))
    }

    @Test
    fun `R31 matches the whole name with its hyphen`() {
        assertEquals(listOf("anna"), uidsFor("anna-m", compoundNames))
    }

    @Test
    fun `R31 does not match the middle of a word`() {
        assertTrue(uidsFor("aria", compoundNames).isEmpty())
    }

    @Test
    fun `R31 apostrophes and dots split words`() {
        assertEquals(setOf("conan", "pat"), uidsFor("brien", compoundNames).toSet())
        assertEquals(listOf("js"), uidsFor("smith", compoundNames))
    }

    @Test
    fun `R31 a nameless contact is searched by email rules only`() {
        val nameless = listOf(
            contact("x", "x@gmail.com", "x@gmail.com"),
            contact("y", "Y@Gmail.com", "y@gmail.com"),
            contact("z", "", "z@gmail.com"),
        )

        assertTrue(uidsFor("gmail", nameless).isEmpty())
        assertTrue(uidsFor("com", nameless).isEmpty())
        assertEquals(listOf("x"), uidsFor("x", nameless))
        assertEquals(listOf("z"), uidsFor("z", nameless))
    }

    @Test
    fun `R9 orders by shared time descending then by label`() {
        val team = listOf(
            contact("ann", "Ann Park", "team.ann@x.com", sharedAt = 30),
            contact("ivan", "Иван Петров", "team.ivan@x.com", sharedAt = 50),
            contact("bob", "Bob Lee", "team.bob@x.com", sharedAt = 50),
        )

        assertEquals(listOf("bob", "ivan", "ann"), uidsFor("team", team))
    }

    @Test
    fun `R9 label tie break ignores case and is independent of uid and email`() {
        val team = listOf(
            contact("a", "Bella", "team.a@x.com", sharedAt = 7),
            contact("z", "alex", "team.z@x.com", sharedAt = 7),
        )

        assertEquals(listOf("z", "a"), uidsFor("team", team))
    }

    @Test
    fun `R9 label tie break puts latin before cyrillic`() {
        val team = listOf(
            contact("a", "Анна", "team.a@x.com", sharedAt = 7),
            contact("z", "Zed", "team.z@x.com", sharedAt = 7),
        )

        assertEquals(listOf("z", "a"), uidsFor("team", team))
    }

    @Test
    fun `R9 label tie break uses the email when the name is empty`() {
        val team = listOf(
            contact("a", "", "team.a@x.com", sharedAt = 7),
            contact("z", "Ann", "team.z@x.com", sharedAt = 7),
        )

        assertEquals(listOf("z", "a"), uidsFor("team", team))
    }

    @Test
    fun `R10 returns at most five by shared time`() {
        val team = (1..7).map { contact("u$it", "User $it", "team.u$it@x.com", sharedAt = it.toLong()) }

        assertEquals(listOf("u7", "u6", "u5", "u4", "u3"), uidsFor("team", team))
    }

    @Test
    fun `R11 input equal to a candidate email suggests nobody`() {
        assertTrue(shareSuggestions(everyone, "Bob.Lee@example.com ").isEmpty())
        assertEquals(listOf("bob"), uidsFor("bob.lee@example.co"))
    }

    @Test
    fun `R4 excluded people are never suggested`() {
        val team = listOf(
            contact("me", "Me", "team.me@x.com"),
            contact("bob", "Bob", "team.bob@x.com"),
            contact("ann", "Ann", "team.ann@x.com"),
        )

        val result = shareSuggestions(team, "team", exclude = setOf(UserId("me"), UserId("bob")))

        assertEquals(listOf("ann"), result.map { it.uid.value })
    }

    @Test
    fun `R4 excluded person full email does not hide other suggestions`() {
        val team = listOf(
            contact("bob", "Bob", "bob@x.com"),
            contact("bobby", "Bobby", "bob@x.com.au"),
        )

        val result = shareSuggestions(team, "bob@x.com", exclude = setOf(UserId("bob")))

        assertEquals(listOf("bobby"), result.map { it.uid.value })
    }

    @Test
    fun `R13 label is the name when it differs from the email`() {
        assertEquals("Bob Lee", bob.label)
        assertEquals("bob.lee@example.com", bob.secondLine)
    }

    @Test
    fun `R13 label falls back to the email for empty blank or equal name`() {
        listOf("", "   ", "BOB.lee@example.com").forEach { name ->
            val person = contact("bob", name, "bob.lee@example.com")
            assertEquals("bob.lee@example.com", person.label)
            assertNull(person.secondLine)
        }
    }

    @Test
    fun `R28 no candidates or no matches suggests nobody`() {
        assertTrue(shareSuggestions(emptyList(), "b").isEmpty())
        assertTrue(shareSuggestions(emptyList(), "bob.lee@example.com").isEmpty())
        assertTrue(shareSuggestions(everyone, "z9").isEmpty())
    }
}
