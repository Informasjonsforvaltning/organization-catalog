package no.digdir.organizationcatalog.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.ConstraintViolationException
import no.digdir.organizationcatalog.configuration.AppProperties
import no.digdir.organizationcatalog.configuration.BEARER_AUTH
import no.digdir.organizationcatalog.jena.ExternalUrls
import no.digdir.organizationcatalog.jena.JenaType
import no.digdir.organizationcatalog.jena.acceptHeaderToJenaType
import no.digdir.organizationcatalog.jena.jenaResponse
import no.digdir.organizationcatalog.jena.mediaType
import no.digdir.organizationcatalog.model.Organization
import no.digdir.organizationcatalog.security.EndpointPermissions
import no.digdir.organizationcatalog.service.OrganizationCatalogService
import no.digdir.organizationcatalog.utils.isOrganizationNumber
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.transaction.TransactionSystemException
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.concurrent.TimeUnit

// Overrides Spring Security's default "no-store". Kept short because the
// collection grows whenever an unknown organisation is looked up and fetched
// from Enhetsregisteret.
private val PUBLIC_CACHE: CacheControl = CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic()

// Vary on Accept is required: these URLs serve JSON, Turtle, JSON-LD, RDF/XML
// and RDF/JSON from the same path, so a shared cache must key on it.
private fun cachedOk(body: Any, jenaType: JenaType): ResponseEntity<Any> = ResponseEntity
    .ok()
    .contentType(jenaType.mediaType())
    .cacheControl(PUBLIC_CACHE)
    .varyBy(HttpHeaders.ACCEPT)
    .body(body)

private val LOGGER = LoggerFactory.getLogger(OrganizationsController::class.java)

private const val ORG_NUMBER_PATTERN = "^[0-9]{9}$"

private const val RDF_DESCRIPTION =
    "The RDF formats (Turtle, RDF/XML, RDF/JSON and JSON-LD) hold the same graph. Each organization is a " +
        "`rov:RegisteredOrganization` and `foaf:Agent`, described with the Registered Organization Vocabulary (`rov`), " +
        "the Organization Ontology (`org`), FOAF (`foaf`), DCMI Metadata Terms (`dct`), ADMS (`adms`) and SKOS (`skos`). " +
        "Properties these lack, such as `br:orgPath` and `br:municipality`, come from the catalog's own ontology (`br`). " +
        "Turtle is returned when the Accept header is missing or `*/*`."

private const val RDF_SCHEMA_DESCRIPTION = "RDF graph of `rov:RegisteredOrganization` resources"

@Tag(name = "Organizations", description = "Look up and maintain organizations")
@CrossOrigin
@RestController
@RequestMapping("/organizations")
open class OrganizationsController(
    private val catalogService: OrganizationCatalogService,
    private val appProperties: AppProperties,
    private val endpointPermissions: EndpointPermissions,
) {
    @Operation(
        summary = "Update an organization",
        description = "Properties that are left out keep their current value, except `subordinate`: always send it, " +
            "since it is set to false when left out. `organizationId`, `norwegianRegistry` and `orgStatus` can not be changed.",
    )
    @SecurityRequirement(name = BEARER_AUTH)
    @ApiResponse(responseCode = "200", description = "The updated organization")
    @ApiResponse(
        responseCode = "400",
        description = "The id is not a nine digit organization number, or the organization is invalid",
        content = [Content()],
    )
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = [Content()])
    @ApiResponse(responseCode = "403", description = "The token lacks system administrator access", content = [Content()])
    @ApiResponse(responseCode = "404", description = "The organization was not found", content = [Content()])
    @ApiResponse(responseCode = "409", description = "The update conflicts with stored data", content = [Content()])
    @PutMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE], consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun updateOrganization(
        @AuthenticationPrincipal jwt: Jwt,
        @Parameter(
            description = "Organization number, nine digits",
            schema = Schema(type = "string", pattern = ORG_NUMBER_PATTERN, example = "991825827"),
        )
        @PathVariable
        id: String,
        @RequestBody organization: Organization,
    ): ResponseEntity<Organization> = when {
        !id.isOrganizationNumber() -> {
            ResponseEntity(HttpStatus.BAD_REQUEST)
        }

        !endpointPermissions.hasAdminPermission(jwt) -> {
            ResponseEntity(HttpStatus.FORBIDDEN)
        }

        else -> {
            try {
                LOGGER.debug("update organization $id")
                catalogService
                    .updateEntry(id, organization)
                    ?.let { updated -> ResponseEntity(updated, HttpStatus.OK) }
                    ?: ResponseEntity(HttpStatus.NOT_FOUND)
            } catch (exception: Exception) {
                LOGGER.error("error updating organization $id", exception)
                when {
                    exception is ConstraintViolationException -> {
                        ResponseEntity<Organization>(HttpStatus.BAD_REQUEST)
                    }

                    exception is TransactionSystemException &&
                        exception.rootCause is ConstraintViolationException -> {
                        ResponseEntity<Organization>(HttpStatus.BAD_REQUEST)
                    }

                    exception is DataIntegrityViolationException -> {
                        ResponseEntity(HttpStatus.CONFLICT)
                    }

                    else -> {
                        ResponseEntity(HttpStatus.INTERNAL_SERVER_ERROR)
                    }
                }
            }
        }
    }

    @Operation(
        summary = "Get an organization by organization number",
        description = "An organization that is not in the catalog is fetched from Enhetsregisteret and added. " + RDF_DESCRIPTION,
    )
    @ApiResponse(
        responseCode = "200",
        description = "The organization",
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = Organization::class),
            ),
            Content(
                mediaType = "text/turtle",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/ld+json",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/rdf+json",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/rdf+xml",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "303",
        description = "Redirect to the organization in Enhetsregisteret, when the Accept header contains text/html",
        content = [Content()],
    )
    @ApiResponse(responseCode = "400", description = "The id is not a nine digit organization number", content = [Content()])
    @ApiResponse(responseCode = "404", description = "The organization was not found", content = [Content()])
    @ApiResponse(responseCode = "406", description = "None of the formats in the Accept header are supported", content = [Content()])
    @GetMapping(
        "/{id}",
        produces = [
            "application/json",
            "application/ld+json",
            "application/rdf+json",
            "application/rdf+xml",
            "text/turtle",
        ],
    )
    fun getOrganizationById(
        @Parameter(hidden = true)
        @RequestHeader(HttpHeaders.ACCEPT)
        accept: String?,
        @Parameter(
            description = "Organization number, nine digits",
            schema = Schema(type = "string", pattern = ORG_NUMBER_PATTERN, example = "991825827"),
        )
        @PathVariable
        id: String,
    ): ResponseEntity<Any> {
        if (!id.isOrganizationNumber()) {
            return ResponseEntity(HttpStatus.BAD_REQUEST)
        } else {
            LOGGER.debug("get organization $id")
            val jenaType = acceptHeaderToJenaType(accept)
            val organization = catalogService.getByOrgnr(id)

            val urls =
                ExternalUrls(
                    organizationCatalog = appProperties.organizationCatalogUrl,
                    municipality = appProperties.municipalityUrl,
                )

            return when {
                organization == null -> ResponseEntity(HttpStatus.NOT_FOUND)
                jenaType == JenaType.NOT_ACCEPTABLE -> ResponseEntity(HttpStatus.NOT_ACCEPTABLE)
                jenaType == JenaType.NOT_JENA -> cachedOk(organization, jenaType)
                else -> cachedOk(organization.jenaResponse(jenaType, urls), jenaType)
            }
        }
    }

    @Operation(
        summary = "List organizations",
        description = "Returns the organizations that match all the given filters, or the whole catalog when no filters are given. " +
            RDF_DESCRIPTION,
    )
    @ApiResponse(
        responseCode = "200",
        description = "The matching organizations",
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                array = ArraySchema(schema = Schema(implementation = Organization::class)),
            ),
            Content(
                mediaType = "text/turtle",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/ld+json",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/rdf+json",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
            Content(
                mediaType = "application/rdf+xml",
                schema = Schema(type = "string", description = RDF_SCHEMA_DESCRIPTION),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "400",
        description = "At least one organizationId is not a nine digit organization number",
        content = [Content()],
    )
    @ApiResponse(responseCode = "406", description = "None of the formats in the Accept header are supported", content = [Content()])
    @GetMapping(
        produces = [
            "application/json",
            "application/ld+json",
            "application/rdf+json",
            "application/rdf+xml",
            "text/turtle",
        ],
    )
    fun getOrganizations(
        @Parameter(hidden = true)
        @RequestHeader(HttpHeaders.ACCEPT)
        accept: String?,
        @Parameter(description = "Filter by name. Matches any part of the name, ignoring case", example = "direktorat")
        @RequestParam(required = false)
        name: String?,
        @Parameter(
            description = "Filter by placement in the administrative hierarchy. " +
                "Returns organizations with an orgPath that starts with the given value",
            example = "/STAT/912660680",
        )
        @RequestParam(required = false)
        orgPath: String?,
        @Parameter(
            description = "Filter by organization numbers. Repeat the parameter to ask for several",
            array = ArraySchema(schema = Schema(type = "string", pattern = ORG_NUMBER_PATTERN)),
        )
        @RequestParam(required = false)
        organizationId: List<String>?,
        @Parameter(
            description = "Whether to include subordinate units (underenheter)",
            schema = Schema(type = "boolean", defaultValue = "true"),
        )
        @RequestParam(name = "includesubordinate", required = false)
        includeSubordinate: Boolean = true,
    ): ResponseEntity<Any> {
        if (organizationId?.any { !it.isOrganizationNumber() } ?: false) {
            return ResponseEntity(HttpStatus.BAD_REQUEST)
        } else {
            LOGGER.debug("get organizations")
            val jenaType = acceptHeaderToJenaType(accept)
            val organizations = catalogService.getOrganizations(name, organizationId, orgPath, includeSubordinate)

            val urls =
                ExternalUrls(
                    organizationCatalog = appProperties.organizationCatalogUrl,
                    municipality = appProperties.municipalityUrl,
                )

            return when (jenaType) {
                JenaType.NOT_ACCEPTABLE -> ResponseEntity(HttpStatus.NOT_ACCEPTABLE)
                JenaType.NOT_JENA -> cachedOk(organizations, jenaType)
                else -> cachedOk(organizations.jenaResponse(jenaType, urls), jenaType)
            }
        }
    }

    @Operation(
        summary = "Update an organization from Enhetsregisteret",
        description = "Updates the organization and its parent organizations, and adds those that are not in the catalog.",
    )
    @SecurityRequirement(name = BEARER_AUTH)
    @ApiResponse(responseCode = "200", description = "The updated organization")
    @ApiResponse(responseCode = "400", description = "The id is not a nine digit organization number", content = [Content()])
    @ApiResponse(responseCode = "401", description = "Missing or invalid token", content = [Content()])
    @ApiResponse(responseCode = "403", description = "The token lacks system administrator access", content = [Content()])
    @ApiResponse(responseCode = "404", description = "The organization was not found", content = [Content()])
    @PostMapping("/{id}", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun updateFromEnhetsregisteret(
        @AuthenticationPrincipal jwt: Jwt,
        @Parameter(
            description = "Organization number, nine digits",
            schema = Schema(type = "string", pattern = ORG_NUMBER_PATTERN, example = "991825827"),
        )
        @PathVariable
        id: String,
    ): ResponseEntity<Organization> = when {
        !id.isOrganizationNumber() -> {
            ResponseEntity(HttpStatus.BAD_REQUEST)
        }

        !endpointPermissions.hasAdminPermission(jwt) -> {
            ResponseEntity(HttpStatus.FORBIDDEN)
        }

        else -> {
            LOGGER.debug("update organization with id $id with data from Enhetsregisteret")
            catalogService
                .updateEntryFromEnhetsregisteret(id)
                ?.let { updated -> ResponseEntity(updated, HttpStatus.OK) }
                ?: ResponseEntity(HttpStatus.NOT_FOUND)
        }
    }

    @Operation(
        summary = "Get the orgPath of an organization",
        description = "Returns a path below `/ANNET` when the organization is unknown or the value is not an organization number.",
    )
    @ApiResponse(responseCode = "200", description = "The orgPath, for example `/STAT/932384469/991825827`")
    @GetMapping("/orgpath/{org}", produces = [MediaType.TEXT_PLAIN_VALUE])
    fun getOrgPath(
        @Parameter(description = "Organization number", schema = Schema(type = "string", example = "991825827"))
        @PathVariable
        org: String,
    ): ResponseEntity<String> {
        LOGGER.debug("get orgPath for $org")
        return ResponseEntity(catalogService.getOrgPath(org), HttpStatus.OK)
    }
}
