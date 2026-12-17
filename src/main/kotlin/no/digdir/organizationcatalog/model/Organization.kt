package no.digdir.organizationcatalog.model

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "An organization in the catalog. Properties without a value are left out of responses.")
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
data class Organization(
    @field:Schema(
        description = "Organization number, nine digits",
        example = "991825827",
        accessMode = Schema.AccessMode.READ_ONLY,
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val organizationId: String? = null,
    @field:Schema(
        description = "Link to the organization in Enhetsregisteret",
        example = "https://data.brreg.no/enhetsregisteret/api/enheter/991825827",
        accessMode = Schema.AccessMode.READ_ONLY,
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val norwegianRegistry: String? = null,
    @field:Schema(description = "Link to the organization in an international registry")
    val internationalRegistry: String? = null,
    @field:Schema(description = "Name of the organization as registered in Enhetsregisteret", example = "DIGITALISERINGSDIREKTORATET")
    val name: String? = null,
    @field:Schema(description = "Code for the organization form in Enhetsregisteret, for example ORGL, STAT, KOMM or AS", example = "ORGL")
    val orgType: String? = null,
    @field:Schema(
        description = "Placement in the administrative hierarchy: a sector (STAT, FYLKE, KOMMUNE, PRIVAT or ANNET) " +
            "followed by the organization numbers from the top organization down to this one",
        example = "/STAT/932384469/991825827",
    )
    val orgPath: String? = null,
    @field:Schema(description = "Organization number of the parent organization", example = "932384469")
    val subOrganizationOf: String? = null,
    @field:Schema(description = "Date the organization was registered in Enhetsregisteret", example = "2007-10-15")
    val issued: LocalDate? = null,
    @field:Schema(description = "Number of the municipality the organization is located in", example = "0301")
    val municipalityNumber: String? = null,
    @field:Schema(description = "Industry code (NACE)", example = "84.110")
    val industryCode: String? = null,
    @field:Schema(description = "Institutional sector code", example = "6100")
    val sectorCode: String? = null,
    @field:Schema(description = "Preferred display name of the organization")
    val prefLabel: PrefLabel? = null,
    @field:Schema(description = "Whether the organization has normal activity or is liquidated", accessMode = Schema.AccessMode.READ_ONLY)
    val orgStatus: OrgStatus? = null,
    @field:Schema(description = "Homepage as registered in Enhetsregisteret, often without a scheme", example = "www.digdir.no")
    val homepage: String? = null,
    @field:Schema(description = "Whether this is a subordinate unit (underenhet)")
    val subordinate: Boolean = false,
)
