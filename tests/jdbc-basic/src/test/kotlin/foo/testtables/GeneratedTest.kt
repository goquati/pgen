package foo.testtables

import de.quati.kotlin.util.Option
import de.quati.pgen.jdbc.util.transaction
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.public.GeneratedOnlyTestTable
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.public.GeneratedTestTable
import io.kotest.matchers.shouldBe
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.batchInsert
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.BeforeTest
import kotlin.test.Test

class GeneratedTest {
    @BeforeTest
    fun cleanUp() = cleanUp(GeneratedTestTable)

    private fun create(key: String, amount: Int, idByDefault: Option<Int> = Option.Undefined) =
        GeneratedTestTable.CreateEntity(key = key, idByDefault = idByDefault, amount = amount)

    private fun insert(data: GeneratedTestTable.CreateEntity) = db.transaction {
        GeneratedTestTable.insertReturning { data applyTo it }.single().let(GeneratedTestTable.Entity::create)
    }

    @Test
    fun `insert leaves generated columns to the database`() {
        val a = insert(create("a", amount = 2))
        val b = insert(create("b", amount = 3))
        a.amountDouble shouldBe 4
        a.amountDoubleNullable shouldBe 4
        b.idAlways shouldBe a.idAlways + 1
        b.idByDefault shouldBe a.idByDefault + 1
    }

    @Test
    fun `identity by default can be set`() {
        insert(create("a", amount = 2, idByDefault = Option.Some(-5))).idByDefault shouldBe -5
    }

    @Test
    fun `batch insert leaves generated columns to the database`() {
        val rows = db.transaction {
            GeneratedTestTable.batchInsert(listOf(1, 2, 3)) { create("k$it", amount = it) applyTo this }
                .map(GeneratedTestTable.Entity::create)
        }
        rows.map { it.amountDouble } shouldBe listOf(2, 4, 6)
        rows.map { it.idAlways - rows.first().idAlways } shouldBe listOf(0L, 1L, 2L)
    }

    @Test
    fun `update recomputes computed columns`() {
        val before = insert(create("a", amount = 2))
        db.transaction {
            GeneratedTestTable.update({ GeneratedTestTable.key eq "a" }) {
                GeneratedTestTable.UpdateEntity(
                    key = Option.Undefined,
                    idByDefault = Option.Undefined,
                    amount = Option.Some(10),
                ) applyTo it
            }
            GeneratedTestTable.selectAll().single().let(GeneratedTestTable.Entity::create)
        } shouldBe before.copy(amount = 10, amountDouble = 20, amountDoubleNullable = 20)
    }

    @Test
    fun `table without writable columns`() {
        GeneratedOnlyTestTable.CreateEntity().toList() shouldBe emptyList()
        GeneratedOnlyTestTable.UpdateEntity().toList() shouldBe emptyList()
    }
}
