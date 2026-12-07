package foo

import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.LedgerEntry
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.LedgerLink
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import kotlin.test.Test

class ForeignKeysTest {
    @Test
    fun `composite foreign keys pair their columns by position`() {
        LedgerLink.foreignKeys.map { it.references.toList() } shouldContainExactlyInAnyOrder listOf(
            listOf(
                LedgerLink.openedByEntryId to LedgerEntry.entryId,
                LedgerLink.openedByBooked to LedgerEntry.bookedAt,
            ),
            listOf(
                LedgerLink.closedByEntryId to LedgerEntry.entryId,
                LedgerLink.closedByBooked to LedgerEntry.bookedAt,
            ),
        )
    }
}
