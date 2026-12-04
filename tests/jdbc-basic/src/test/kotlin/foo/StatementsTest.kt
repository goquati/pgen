package foo

import de.quati.kotlin.util.getOrThrow
import de.quati.pgen.jdbc.util.transaction
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.countProductsByMinPrice
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.findProductStatuses
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.findProductStatusesFirst
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.findProductsByMinPrice
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.public.OrderStatus
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.public.ProductType
import de.quati.pgen.tests.jdbc.basic.generated.db.foo.public.Products
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test

/** The named statements of tests/statements/foo.sql. */
class StatementsTest {
    @BeforeTest
    fun cleanUp() {
        cleanUpAll()
    }

    private fun createProduct(priceCents: Int, description: String?) {
        createProductFixture { builder ->
            builder[Products.priceCents] = priceCents
            builder[Products.description] = description
        }.getOrThrow()
    }

    private fun findProductPrices(minPriceCents: Int, includeWithoutDescription: Boolean, limit: Long) =
        db.transaction(readOnly = true) {
            runBlocking {
                findProductsByMinPrice(
                    includeWithoutDescription = includeWithoutDescription,
                    limit = limit,
                    minPriceCents = minPriceCents,
                ).toList()
            }
        }.map { it.priceCents }

    @Test
    fun `statement with integer, boolean and bigint parameters`() {
        createProduct(priceCents = 100, description = null)
        createProduct(priceCents = 200, description = "b")
        createProduct(priceCents = 300, description = "c")
        createProduct(priceCents = 400, description = null)

        findProductPrices(minPriceCents = 150, includeWithoutDescription = true, limit = 10) shouldBe listOf(200, 300, 400)
        findProductPrices(minPriceCents = 150, includeWithoutDescription = false, limit = 10) shouldBe listOf(200, 300)
        findProductPrices(minPriceCents = 0, includeWithoutDescription = true, limit = 2) shouldBe listOf(100, 200)
    }

    @Test
    fun `statement with cardinality one`() {
        createProduct(priceCents = 100, description = null)
        createProduct(priceCents = 200, description = "b")
        createProduct(priceCents = 300, description = "c")

        fun countProducts(minPriceCents: Int) = db.transaction(readOnly = true) {
            runBlocking { countProductsByMinPrice(minPriceCents = minPriceCents).productCount }
        }
        countProducts(minPriceCents = 150) shouldBe 2L
        countProducts(minPriceCents = 500) shouldBe 0L
    }

    @Test
    fun `statement with enum columns in the result`() {
        createProductFixture { builder ->
            builder[Products.priceCents] = 100
            builder[Products.type] = ProductType.B
        }.getOrThrow()
        createProductFixture { builder ->
            builder[Products.priceCents] = 200
            builder[Products.type] = ProductType.C
            builder[Products.status] = OrderStatus.PAID
        }.getOrThrow()

        val rows = db.transaction(readOnly = true) { runBlocking { findProductStatuses().toList() } }
        rows.map { Triple(it.priceCents, it.type, it.status) } shouldBe listOf(
            Triple(100, ProductType.B, OrderStatus.PENDING),
            Triple(200, ProductType.C, OrderStatus.PAID),
        )
    }

    @Test
    fun `statement result columns in the order of the select`() {
        createProductFixture { builder ->
            builder[Products.priceCents] = 100
            builder[Products.description] = "a"
            builder[Products.type] = ProductType.B
            builder[Products.status] = OrderStatus.PAID
        }.getOrThrow()

        val row = db.transaction(readOnly = true) { runBlocking { findProductStatusesFirst().toList() } }.single()
        listOf(row.status, row.description, row.priceCents, row.type) shouldBe
            listOf(OrderStatus.PAID, "a", 100, ProductType.B)
    }
}
