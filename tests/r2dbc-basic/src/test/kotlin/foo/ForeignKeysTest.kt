package foo

import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.LedgerEntry
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.LedgerLink
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.PartitionedEvent
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.PartitionedEventRef
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import kotlin.test.Test

class ForeignKeysTest {
    @Test
    fun `composite foreign keys pair their columns by position and keep their name`() {
        LedgerLink.foreignKeys.map { it.customFkName to it.references.toList() } shouldContainExactlyInAnyOrder listOf(
            "ledger_link_opened_by_fk" to listOf(
                LedgerLink.openedByEntryId to LedgerEntry.entryId,
                LedgerLink.openedByBooked to LedgerEntry.bookedAt,
            ),
            "ledger_link_closed_by_fk" to listOf(
                LedgerLink.closedByEntryId to LedgerEntry.entryId,
                LedgerLink.closedByBooked to LedgerEntry.bookedAt,
            ),
        )
    }

    @Test
    fun `a foreign key to a partitioned table is not repeated for its partitions`() {
        PartitionedEventRef.foreignKeys.map { it.customFkName to it.references.toList() } shouldContainExactly listOf(
            "partitioned_event_ref_event_fk" to listOf(
                PartitionedEventRef.eventId to PartitionedEvent.id,
                PartitionedEventRef.eventCreatedAt to PartitionedEvent.createdAt,
            ),
        )
    }
}
