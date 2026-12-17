package no.digdir.organizationcatalog.contract

import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import no.digdir.organizationcatalog.model.Organization
import no.digdir.organizationcatalog.model.PrefLabel
import no.digdir.organizationcatalog.utils.ApiTestContext
import no.digdir.organizationcatalog.utils.Expect
import no.digdir.organizationcatalog.utils.JenaAndHeader
import no.digdir.organizationcatalog.utils.NOT_UPDATED_0
import no.digdir.organizationcatalog.utils.NOT_UPDATED_1
import no.digdir.organizationcatalog.utils.NOT_UPDATED_2
import no.digdir.organizationcatalog.utils.ORG_0
import no.digdir.organizationcatalog.utils.ORG_1
import no.digdir.organizationcatalog.utils.ORG_2
import no.digdir.organizationcatalog.utils.PARENT_ORG
import no.digdir.organizationcatalog.utils.UPDATED_0
import no.digdir.organizationcatalog.utils.UPDATED_1
import no.digdir.organizationcatalog.utils.UPDATED_2
import no.digdir.organizationcatalog.utils.UPDATE_VALUES
import no.digdir.organizationcatalog.utils.apiAuthorizedRequest
import no.digdir.organizationcatalog.utils.apiConnect
import no.digdir.organizationcatalog.utils.apiGet
import no.digdir.organizationcatalog.utils.jwk.Access
import no.digdir.organizationcatalog.utils.jwk.JwtToken
import no.digdir.organizationcatalog.utils.resetDB
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.HttpStatus
import org.springframework.test.context.ContextConfiguration

private val turtle = JenaAndHeader("text/turtle", "TURTLE")
private val ldjson = JenaAndHeader("application/ld+json", "JSONLD")
private val rdfjson = JenaAndHeader("application/rdf+json", "RDF/JSON")
private val rdfxml = JenaAndHeader("application/rdf+xml", "RDFXML")
private val mapper =
    jacksonObjectMapper()
        .registerModule(JavaTimeModule())
        .findAndRegisterModules()

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(
    properties = ["spring.profiles.active=test"],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
)
@ContextConfiguration(initializers = [ApiTestContext.Initializer::class])
@Tag("contract")
internal class OrganizationsApi : ApiTestContext() {
    @LocalServerPort
    var port: Int = 0

    @BeforeAll
    fun resetDatabase() {
        resetDB()
    }

    @Nested
    internal inner class CachingHeaders {
        @Test
        fun `collection is publicly cacheable and varies on Accept`() {
            val connection = apiConnect("/organizations", port, "application/json")

            Assertions.assertEquals(HttpStatus.OK.value(), connection.responseCode)
            Assertions.assertEquals("max-age=300, public", connection.getHeaderField("Cache-Control"))
            Assertions.assertTrue(
                connection.getHeaderField("Vary").contains("Accept", ignoreCase = true),
                "Vary must include Accept: " + connection.getHeaderField("Vary"),
            )
        }

        // The ETag must stay weak; a strong one silently disables compression.
        @Test
        fun `collection returns a weak ETag`() {
            val connection = apiConnect("/organizations", port, "application/json")

            Assertions.assertEquals(HttpStatus.OK.value(), connection.responseCode)
            val etag = connection.getHeaderField("ETag")
            Assertions.assertNotNull(etag, "no ETag on the response")
            Assertions.assertTrue(etag.startsWith("W/"), "ETag must be weak, was: $etag")
        }

        @Test
        fun `revalidating with If-None-Match returns 304`() {
            val etag = apiConnect("/organizations", port, "application/json").getHeaderField("ETag")

            val revalidated = apiConnect("/organizations", port, "application/json", listOf("If-None-Match" to etag))

            Assertions.assertEquals(HttpStatus.NOT_MODIFIED.value(), revalidated.responseCode)
        }

        @Test
        fun `collection is gzipped`() {
            val connection = apiConnect("/organizations", port, "application/json", listOf("Accept-Encoding" to "gzip"))

            Assertions.assertEquals(HttpStatus.OK.value(), connection.responseCode)
            Assertions.assertEquals(
                "gzip",
                connection.getHeaderField("Content-Encoding"),
                "response was not compressed; headers: " + connection.headerFields,
            )
        }

        @Test
        fun `single organization is publicly cacheable`() {
            val connection = apiConnect("/organizations/${ORG_0.organizationId}", port, "application/json")

            Assertions.assertEquals(HttpStatus.OK.value(), connection.responseCode)
            Assertions.assertEquals("max-age=300, public", connection.getHeaderField("Cache-Control"))
        }
    }

    @Test
    fun pingTest() {
        val response = apiGet("/ping", port, "text/plain")["body"]
        Expect(response).to_equal("pong")
    }

    @Nested
    internal inner class GetOrganizationById {
        @Test
        fun whenEmptyResult404() {
            val status = apiGet("/organizations/123123123", port, "application/json")["status"]
            Expect(status).to_equal(HttpStatus.NOT_FOUND.value())
        }

        @Test
        fun wrongAcceptHeader() {
            val status = apiGet("/organizations/${ORG_0.organizationId}", port, "text/plain")["status"]
            Expect(status).to_equal(HttpStatus.NOT_ACCEPTABLE.value())
        }

        @Test
        fun badRequestWhenInvalidId() {
            val status = apiGet("/organizations/123", port, "application/json")["status"]
            Expect(status).to_equal(HttpStatus.BAD_REQUEST.value())
        }

        @Test
        fun getById() {
            val response0 = apiGet("/organizations/${ORG_0.organizationId}", port, turtle.acceptHeader)["body"]
            val response1 = apiGet("/organizations/${ORG_1.organizationId}", port, turtle.acceptHeader)["body"]
            val response2 = apiGet("/organizations/${ORG_2.organizationId}", port, turtle.acceptHeader)["body"]

            Expect(response0).isomorphic_with_response_in_file("getBrreg.ttl", turtle.jenaType)
            Expect(response1).isomorphic_with_response_in_file("getATB.ttl", turtle.jenaType)
            Expect(response2).isomorphic_with_response_in_file("getForsvaret.ttl", turtle.jenaType)
        }
    }

    @Nested
    internal inner class GetOrganizations {
        @Test
        fun missingAcceptHeader() {
            val status = apiGet("/organizations", port, null)["status"]
            Expect(status).to_equal(HttpStatus.OK.value())
        }

        @Test
        fun okWhenEmptyResult() {
            val response = apiGet("/organizations?name=NameDoesNotExist", port, "application/json")
            Expect(response["status"]).to_equal(HttpStatus.OK.value())
            Expect(response["body"]).to_equal("[]")
        }

        @Test
        fun okGetAll() {
            val response = apiGet("/organizations", port, "application/json")
            val body: List<Organization> = mapper.readValue(response["body"] as String)
            Expect(response["status"]).to_equal(HttpStatus.OK.value())
            Expect(body.size).to_equal(9)
        }

        @Test
        fun okGetAllExcludeSubordinateOrganizations() {
            val response = apiGet("/organizations?includesubordinate=false", port, "application/json")
            val body: List<Organization> = mapper.readValue(response["body"] as String)
            Expect(response["status"]).to_equal(HttpStatus.OK.value())
            Expect(body.size).to_equal(8)
        }

        @Test
        fun getByNameSeveralPossibilities() {
            val response = apiGet("/organizations?name=ET", port, turtle.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("searchByName.ttl", turtle.jenaType)
        }

        @Test
        fun getByNameSingle() {
            val response = apiGet("/organizations?name=forsvaret", port, ldjson.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("getForsvaret.ttl", ldjson.jenaType)
        }

        @Test
        fun getByOrgidSeveralPossibilities() {
            val response =
                apiGet("/organizations?organizationId=974760673,994686011", port, turtle.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("searchByOrgId.ttl", turtle.jenaType)
        }

        @Test
        fun getByOrgidSingle() {
            val response = apiGet("/organizations?organizationId=994686011", port, rdfxml.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("getATB.ttl", rdfxml.jenaType)
        }

        @Test
        fun badRequestWhenInvalidId() {
            val response = apiGet("/organizations?organizationId=invalid", port, rdfxml.acceptHeader)
            Expect(response["status"]).to_equal(HttpStatus.BAD_REQUEST.value())
        }

        @Test
        fun getByOrgidAndName() {
            val response =
                apiGet("/organizations?name=ET&organizationId=974760673,994686011", port, rdfxml.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("getBrreg.ttl", rdfxml.jenaType)
        }

        @Test
        fun getByOrgPath() {
            val response =
                apiGet("/organizations?orgPath=%2FSTAT%2F912660680", port, rdfxml.acceptHeader)["body"]
            Expect(response).isomorphic_with_response_in_file("getBrreg.ttl", rdfxml.jenaType)
        }
    }

    @Nested
    internal inner class ContentNegotiation {
        @Test
        fun `xml is not acceptable`() {
            listOf("/organizations", "/organizations/974760673").forEach {
                Expect(apiGet(it, port, "application/xml")["status"]).to_equal(HttpStatus.NOT_ACCEPTABLE.value())
            }
        }

        @Test
        fun `content type matches the format of the body`() {
            val browserAccept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            val expectedTypes =
                mapOf(
                    "*/*" to "text/turtle;charset=UTF-8",
                    browserAccept to "text/turtle;charset=UTF-8",
                    "application/json, text/turtle" to "text/turtle;charset=UTF-8",
                    "text/turtle" to "text/turtle;charset=UTF-8",
                    "application/rdf+xml" to "application/rdf+xml;charset=UTF-8",
                    "application/rdf+json" to "application/rdf+json",
                    "application/ld+json" to "application/ld+json",
                    "application/json" to "application/json",
                    "application/json, text/plain, */*" to "application/json",
                )

            expectedTypes.forEach { (accept, expected) ->
                val connection = apiConnect("/organizations", port, accept)
                Expect(connection.responseCode).to_equal(HttpStatus.OK.value())
                Expect(connection.contentType).to_equal(expected)
            }
            (expectedTypes - browserAccept).forEach { (accept, expected) ->
                val connection = apiConnect("/organizations/974760673", port, accept)
                Expect(connection.contentType).to_equal(expected)
            }
        }

        @Test
        fun `rdf formats are utf-8 encoded`() {
            listOf("*/*", "application/rdf+xml", "application/rdf+json", "application/ld+json").forEach { accept ->
                val body = apiConnect("/organizations/974760673", port, accept).inputStream.readBytes().toString(Charsets.UTF_8)
                Expect(body).to_contain("Brønnøysundregistrene")
            }
        }
    }

    @Nested
    internal inner class UpdateOrganization {
        @Test
        fun unauthorizedWhenNotLoggedIn() {
            val response = apiAuthorizedRequest("/organizations/994686011", port, "{}", null, "PUT")
            Expect(response["status"]).to_equal(HttpStatus.UNAUTHORIZED.value())
        }

        @Test
        fun forbiddenWhenNotAdmin() {
            val response =
                apiAuthorizedRequest(
                    "/organizations/994686011",
                    port,
                    "{}",
                    JwtToken(Access.ORG_READ).toString(),
                    "PUT",
                )
            Expect(response["status"]).to_equal(HttpStatus.FORBIDDEN.value())
        }

        @Test
        fun notFoundWhenIdNotAvailableInDB() {
            val response =
                apiAuthorizedRequest("/organizations/123123123", port, "{}", JwtToken(Access.ROOT).toString(), "PUT")
            Expect(response["status"]).to_equal(HttpStatus.NOT_FOUND.value())
        }

        @Test
        fun badRequestWhenInvalidId() {
            val response =
                apiAuthorizedRequest("/organizations/123", port, "{}", JwtToken(Access.ROOT).toString(), "PUT")
            Expect(response["status"]).to_equal(HttpStatus.BAD_REQUEST.value())
        }

        @Test
        fun badRequestOnBlankName() {
            val blankName = Organization(name = "  ")
            val response =
                apiAuthorizedRequest(
                    "/organizations/${ORG_0.organizationId}",
                    port,
                    mapper.writeValueAsString(blankName),
                    JwtToken(Access.ROOT).toString(),
                    "PUT",
                )
            Expect(response["status"]).to_equal(HttpStatus.BAD_REQUEST.value())
        }

        @Test
        fun noValuesUpdated() {
            val orgId = ORG_0.organizationId
            val nullValues = Organization(prefLabel = PrefLabel())

            val preValues: Organization =
                mapper.readValue(apiGet("/organizations/$orgId", port, "application/json")["body"] as String)

            val response =
                apiAuthorizedRequest(
                    "/organizations/$orgId",
                    port,
                    mapper.writeValueAsString(nullValues),
                    JwtToken(Access.ROOT).toString(),
                    "PUT",
                )
            Expect(response["status"]).to_equal(HttpStatus.OK.value())
            val updated: Organization = mapper.readValue(response["body"] as String)
            Expect(updated).to_equal(preValues)
        }

        @Test
        fun updateOnlyName() {
            val orgId = NOT_UPDATED_0.organizationId
            val newName = Organization(name = UPDATED_0.name)

            val preValues: Organization =
                mapper.readValue(apiGet("/organizations/$orgId", port, "application/json")["body"] as String)
            Expect(preValues).to_equal(NOT_UPDATED_0)

            val updated: Organization =
                mapper.readValue(
                    apiAuthorizedRequest(
                        "/organizations/$orgId",
                        port,
                        mapper.writeValueAsString(newName),
                        JwtToken(Access.ROOT).toString(),
                        "PUT",
                    )["body"] as String,
                )
            Expect(updated).to_equal(UPDATED_0)
        }

        @Test
        fun updateAllValuesExceptOrganizationIdAndNorwegianRegistry() {
            val orgId = NOT_UPDATED_1.organizationId
            val oldValues: Organization =
                mapper.readValue(apiGet("/organizations/$orgId", port, "application/json")["body"] as String)
            Expect(oldValues).to_equal(NOT_UPDATED_1)

            val updated: Organization =
                mapper.readValue(
                    apiAuthorizedRequest(
                        "/organizations/$orgId",
                        port,
                        mapper.writeValueAsString(UPDATE_VALUES),
                        JwtToken(Access.ROOT).toString(),
                        "PUT",
                    )["body"] as String,
                )
            Expect(updated).to_equal(UPDATED_1)
        }
    }

    @Nested
    internal inner class GetOrgPath {
        @Test
        fun returnsOrgPathForOrganization() {
            val orgPath = apiGet("/organizations/orgpath/${ORG_0.organizationId}", port, "text/plain")["body"] as String
            Expect(orgPath).to_equal(ORG_0.orgPath)
        }

        @Test
        fun createsDefaultOrgPathWhenNotFound() {
            val orgPath = apiGet("/organizations/orgpath/123", port, "text/plain")["body"] as String
            Expect(orgPath).to_equal("/ANNET/123")
        }
    }

    @Nested
    internal inner class UpdateFromEnhetsregisteret {
        @Test
        fun unauthorizedWhenNotLoggedIn() {
            val response = apiAuthorizedRequest("/organizations/123456789", port, null, null, "POST")
            Expect(response["status"]).to_equal(HttpStatus.UNAUTHORIZED.value())
        }

        @Test
        fun forbiddenWhenNotAdmin() {
            val response =
                apiAuthorizedRequest(
                    "/organizations/123456789",
                    port,
                    null,
                    JwtToken(Access.ORG_READ).toString(),
                    "POST",
                )
            Expect(response["status"]).to_equal(HttpStatus.FORBIDDEN.value())
        }

        @Test
        fun notFoundWhenIdNotAvailableInDB() {
            val response =
                apiAuthorizedRequest("/organizations/123123123", port, null, JwtToken(Access.ROOT).toString(), "POST")
            Expect(response["status"]).to_equal(HttpStatus.NOT_FOUND.value())
        }

        @Test
        fun badRequestWhenInvalidId() {
            val response =
                apiAuthorizedRequest("/organizations/123", port, null, JwtToken(Access.ROOT).toString(), "POST")
            Expect(response["status"]).to_equal(HttpStatus.BAD_REQUEST.value())
        }

        @Test
        fun updateFromEnhetsregisteret() {
            val orgId = NOT_UPDATED_2.organizationId
            val oldValues: Organization =
                mapper.readValue(apiGet("/organizations/$orgId", port, "application/json")["body"] as String)
            Expect(oldValues).to_equal(NOT_UPDATED_2)

            val parentId = PARENT_ORG.organizationId
            val parentValues: Organization =
                mapper.readValue(apiGet("/organizations/$parentId", port, "application/json")["body"] as String)
            Expect(parentValues).to_equal(PARENT_ORG)

            val updated: Organization =
                mapper.readValue(
                    apiAuthorizedRequest(
                        "/organizations/$orgId",
                        port,
                        null,
                        JwtToken(Access.ROOT).toString(),
                        "POST",
                    )["body"] as String,
                )
            Expect(updated).to_equal(UPDATED_2)

            val updatedParent: Organization =
                mapper.readValue(apiGet("/organizations/$parentId", port, "application/json")["body"] as String)
            Expect(updatedParent).to_equal(PARENT_ORG.copy(prefLabel = PrefLabel(nb = "Teststaten")))
        }
    }
}
