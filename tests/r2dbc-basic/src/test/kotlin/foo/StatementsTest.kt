package foo

import de.quati.kotlin.util.getOrThrow
import de.quati.pgen.r2dbc.util.suspendTransaction
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.countProductsByMinPrice
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.findProductStatuses
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.findProductStatusesFirst
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.findProductsByMinPrice
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.OrderStatus
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.ProductType
import de.quati.pgen.tests.r2dbc.basic.generated.db.foo.public.Products
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test

/** The named statements of tests/statements/foo.sql. */
class StatementsTest {
    @BeforeTest
    fun cleanUp(): Unit = runBlocking { cleanUpAll() }

    private suspend fun createProduct(priceCents: Int, description: String?) {
        createProductFixture { builder ->
            builder[Products.priceCents] = priceCents
            builder[Products.description] = description
        }.getOrThrow()
    }

    private suspend fun findProductPrices(minPriceCents: Int, includeWithoutDescription: Boolean, limit: Long) =
        db.suspendTransaction(readOnly = true) {
            findProductsByMinPrice(
                includeWithoutDescription = includeWithoutDescription,
                limit = limit,
                minPriceCents = minPriceCents,
            ).toList()
        }.map { it.priceCents }

    @Test
    fun `statement with integer, boolean and bigint parameters`(): Unit = runBlocking {
        createProduct(priceCents = 100, description = null)
        createProduct(priceCents = 200, description = "b")
        createProduct(priceCents = 300, description = "c")
        createProduct(priceCents = 400, description = null)

        findProductPrices(minPriceCents = 150, includeWithoutDescription = true, limit = 10) shouldBe listOf(200, 300, 400)
        findProductPrices(minPriceCents = 150, includeWithoutDescription = false, limit = 10) shouldBe listOf(200, 300)
        findProductPrices(minPriceCents = 0, includeWithoutDescription = true, limit = 2) shouldBe listOf(100, 200)
    }

    @Test
    fun `statement with cardinality one`(): Unit = runBlocking {
        createProduct(priceCents = 100, description = null)
        createProduct(priceCents = 200, description = "b")
        createProduct(priceCents = 300, description = "c")

        suspend fun countProducts(minPriceCents: Int) = db.suspendTransaction(readOnly = true) {
            countProductsByMinPrice(minPriceCents = minPriceCents).productCount
        }
        countProducts(minPriceCents = 150) shouldBe 2L
        countProducts(minPriceCents = 500) shouldBe 0L
    }

    @Test
    fun `statement with enum columns in the result`(): Unit = runBlocking {
        createProductFixture { builder ->
            builder[Products.priceCents] = 100
            builder[Products.type] = ProductType.B
        }.getOrThrow()
        createProductFixture { builder ->
            builder[Products.priceCents] = 200
            builder[Products.type] = ProductType.C
            builder[Products.status] = OrderStatus.PAID
        }.getOrThrow()

        val rows = db.suspendTransaction(readOnly = true) { findProductStatuses().toList() }
        rows.map { Triple(it.priceCents, it.type, it.status) } shouldBe listOf(
            Triple(100, ProductType.B, OrderStatus.PENDING),
            Triple(200, ProductType.C, OrderStatus.PAID),
        )
    }

    @Test
    fun `statement result columns in the order of the select`(): Unit = runBlocking {
        createProductFixture { builder ->
            builder[Products.priceCents] = 100
            builder[Products.description] = "a"
            builder[Products.type] = ProductType.B
            builder[Products.status] = OrderStatus.PAID
        }.getOrThrow()

        val row = db.suspendTransaction(readOnly = true) { findProductStatusesFirst().toList() }.single()
        listOf(row.status, row.description, row.priceCents, row.type) shouldBe
            listOf(OrderStatus.PAID, "a", 100, ProductType.B)
    }
}
