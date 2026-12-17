package no.digdir.organizationcatalog.model

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Preferred name per language")
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
data class PrefLabel(
    @field:Schema(description = "Name in Norwegian Bokmål", example = "Digitaliseringsdirektoratet")
    val nb: String? = null,
    @field:Schema(description = "Name in Norwegian Nynorsk")
    val nn: String? = null,
    @field:Schema(description = "Name in English")
    val en: String? = null,
)

fun PrefLabel.toEmbedded() = EmbeddedPrefLabel(nb = nb, nn = nn, en = en)

fun EmbeddedPrefLabel.toPrefLabel() = PrefLabel(nb = nb, nn = nn, en = en)
