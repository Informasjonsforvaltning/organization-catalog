package no.digdir.organizationcatalog.configuration

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Contact
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.info.License
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.servers.Server
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

const val BEARER_AUTH = "bearerAuth"

@Configuration
class OpenApiConfig {
    @Bean
    fun openApi(appProperties: AppProperties): OpenAPI = OpenAPI()
        .info(
            Info()
                .title("National Data Directory Organization Catalog")
                .description(
                    "Provides information about the organizations in the National Data Directory, " +
                        "based on data from the Central Coordinating Register for Legal Entities (Enhetsregisteret).",
                ).version("1.0")
                .contact(
                    Contact()
                        .name("Data.norge.no")
                        .url("https://data.norge.no/en/contact")
                        .email("fellesdatakatalog@digdir.no"),
                ).license(
                    License()
                        .name("Norwegian Licence for Open Government Data (NLOD) 2.0")
                        .url("http://data.norge.no/nlod/no/2.0"),
                ),
        )
        .addServersItem(Server().url(appProperties.organizationCatalogUrl.substringBefore("/organizations")))
        .components(
            Components().addSecuritySchemes(
                BEARER_AUTH,
                SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT"),
            ),
        )
}
