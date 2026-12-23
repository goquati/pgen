package foo.testtables

import de.quati.kotlin.util.Option
import de.quati.pgen.r2dbc.util.suspendTransaction
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.GeneratedOnlyTestTable
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.GeneratedTestTable
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.batchInsert
import org.jetbrains.exposed.v1.r2dbc.insertReturning
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update
import kotlin.test.BeforeTest
import kotlin.test.Test

class GeneratedTest {
    @BeforeTest
    fun cleanUp() = cleanUp(GeneratedTestTable)

    private fun create(key: String, amount: Int, idByDefault: Option<Int> = Option.Undefined) =
        GeneratedTestTable.CreateEntity(key = key, idByDefault = idByDefault, amount = amount)

    private suspend fun insert(data: GeneratedTestTable.CreateEntity) = db.suspendTransaction {
        GeneratedTestTable.insertReturning { data applyTo it }.single().let(GeneratedTestTable.Entity::create)
    }

    @Test
    fun `insert leaves generated columns to the database`(): Unit = runBlocking {
        val a = insert(create("a", amount = 2))
        val b = insert(create("b", amount = 3))
        a.amountDouble shouldBe 4
        a.amountDoubleNullable shouldBe 4
        b.idAlways shouldBe a.idAlways + 1
        b.idByDefault shouldBe a.idByDefault + 1
    }

    @Test
    fun `identity by default can be set`(): Unit = runBlocking {
        insert(create("a", amount = 2, idByDefault = Option.Some(-5))).idByDefault shouldBe -5
    }

    @Test
    fun `batch insert leaves generated columns to the database`(): Unit = runBlocking {
        val rows = db.suspendTransaction {
            GeneratedTestTable.batchInsert(listOf(1, 2, 3)) { create("k$it", amount = it) applyTo this }
                .map(GeneratedTestTable.Entity::create)
        }
        rows.map { it.amountDouble } shouldBe listOf(2, 4, 6)
        rows.map { it.idAlways - rows.first().idAlways } shouldBe listOf(0L, 1L, 2L)
    }

    @Test
    fun `update recomputes computed columns`(): Unit = runBlocking {
        val before = insert(create("a", amount = 2))
        db.suspendTransaction {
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
    fun `multi row batch insert can set the identity in some rows only`(): Unit = runBlocking {
        val rows = db.suspendTransaction {
            GeneratedTestTable.batchInsert(
                data = listOf<Pair<String, Option<Int>>>(
                    "a" to Option.Undefined, "b" to Option.Some(-7), "c" to Option.Undefined,
                ),
                useMultiRowValues = true,
            ) { (key, id) -> create(key, amount = 1, idByDefault = id) applyTo this }
                .map(GeneratedTestTable.Entity::create)
        }
        rows.map { it.key } shouldBe listOf("a", "b", "c")
        rows.map { it.idByDefault == -7 } shouldBe listOf(false, true, false)
    }

    @Test
    fun `table without writable columns`(): Unit = runBlocking {
        cleanUp(GeneratedOnlyTestTable)
        db.suspendTransaction {
            GeneratedOnlyTestTable.insertReturning { GeneratedOnlyTestTable.CreateEntity() applyTo it }.single()
            GeneratedOnlyTestTable.selectAll().count()
        } shouldBe 1
        GeneratedOnlyTestTable.UpdateEntity().toList() shouldBe emptyList()
    }
}
