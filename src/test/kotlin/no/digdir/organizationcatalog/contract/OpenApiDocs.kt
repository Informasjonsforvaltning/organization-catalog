package no.digdir.organizationcatalog.contract

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import no.digdir.organizationcatalog.model.Organization
import no.digdir.organizationcatalog.utils.ApiTestContext
import no.digdir.organizationcatalog.utils.apiGet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.HttpStatus
import org.springframework.test.context.ContextConfiguration
import kotlin.reflect.full.memberProperties

private val RDF_TYPES = setOf("text/turtle", "application/ld+json", "application/rdf+json", "application/rdf+xml")

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(
    properties = ["spring.profiles.active=test"],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
@ContextConfiguration(initializers = [ApiTestContext.Initializer::class])
@Tag("contract")
internal class OpenApiDocs : ApiTestContext() {
    @LocalServerPort
    var port: Int = 0

    private lateinit var docs: JsonNode

    @BeforeAll
    fun fetchDocs() {
        val response = apiGet("/v3/api-docs", port, "application/json")
        assertEquals(HttpStatus.OK.value(), response["status"])
        docs = jacksonObjectMapper().readTree(response["body"].toString())
    }

    private fun operation(path: String, method: String = "get"): JsonNode = docs["paths"][path][method]

    private fun content(path: String): JsonNode = operation(path)["responses"]["200"]["content"]

    private fun JsonNode.keys(): Set<String> = fieldNames().asSequence().toSet()

    @Test
    fun `swagger ui is served unauthenticated`() {
        assertEquals(HttpStatus.OK.value(), apiGet("/swagger-ui/index.html", port, "text/html")["status"])
    }

    @Test
    fun `all public and admin endpoints are described, but not the status endpoints`() {
        assertEquals(
            setOf(
                "/organizations",
                "/organizations/{id}",
                "/organizations/orgpath/{org}",
                "/admin/update/stat",
                "/admin/update/fylk",
                "/admin/update/komm",
            ),
            docs["paths"].keys(),
        )
        assertEquals(setOf("get", "put", "post"), docs["paths"]["/organizations/{id}"].keys())
    }

    @Test
    fun `all query parameters of the organization list are described`() {
        val parameters = operation("/organizations")["parameters"].associateBy { it["name"].asText() }

        assertEquals(setOf("name", "orgPath", "organizationId", "includesubordinate"), parameters.keys)
        parameters.values.forEach {
            assertEquals("query", it["in"].asText())
            assertFalse(it["required"].asBoolean())
            assertTrue(it["description"].asText().isNotBlank())
        }
        assertEquals("boolean", parameters.getValue("includesubordinate")["schema"]["type"].asText())
        assertTrue(parameters.getValue("includesubordinate")["schema"]["default"].asBoolean())
        assertEquals("array", parameters.getValue("organizationId")["schema"]["type"].asText())
    }

    @Test
    fun `organization number examples are strings`() {
        listOf("/organizations/{id}", "/organizations/orgpath/{org}").forEach { path ->
            val parameter = operation(path)["parameters"].single { it["in"].asText() == "path" }
            assertEquals("string", parameter["schema"]["type"].asText())
            assertTrue(parameter["schema"]["example"].isTextual)
        }
    }

    @Test
    fun `organization responses have a JSON schema and describe the RDF formats`() {
        val list = content("/organizations")
        val single = content("/organizations/{id}")

        assertEquals("array", list["application/json"]["schema"]["type"].asText())
        assertEquals("#/components/schemas/Organization", list["application/json"]["schema"]["items"]["\$ref"].asText())
        assertEquals("#/components/schemas/Organization", single["application/json"]["schema"]["\$ref"].asText())

        listOf(list, single).forEach { content ->
            assertEquals(RDF_TYPES + "application/json", content.keys())
            RDF_TYPES.forEach { assertTrue(content[it]["schema"]["description"].asText().contains("rov:RegisteredOrganization")) }
        }
        assertTrue(operation("/organizations")["description"].asText().contains("Registered Organization Vocabulary"))
    }

    @Test
    fun `every organization property is described`() {
        val properties = docs["components"]["schemas"]["Organization"]["properties"]

        assertEquals(Organization::class.memberProperties.map { it.name }.toSet(), properties.keys())
        properties.forEach { assertTrue(it["description"].asText().isNotBlank()) }
    }

    @Test
    fun `only the operations that need a token require one`() {
        assertEquals("bearer", docs["components"]["securitySchemes"]["bearerAuth"]["scheme"].asText())
        docs["paths"].forEach { path ->
            path.properties().forEach { (method, operation) -> assertEquals(method != "get", operation.has("security")) }
        }
    }

    @Test
    fun `the server is the configured host`() {
        assertEquals(listOf("http://localhost:5050"), docs["servers"].map { it["url"].asText() })
    }
}
