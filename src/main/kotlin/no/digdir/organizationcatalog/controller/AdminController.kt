package no.digdir.organizationcatalog.controller

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import no.digdir.organizationcatalog.configuration.BEARER_AUTH
import no.digdir.organizationcatalog.security.EndpointPermissions
import no.digdir.organizationcatalog.service.OrganizationCatalogService
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.CrossOrigin
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Admin", description = "Bulk updates from Enhetsregisteret. Requires a token with system administrator access.")
@SecurityRequirement(name = BEARER_AUTH)
@ApiResponse(responseCode = "200", description = "The update has completed", content = [Content()])
@ApiResponse(responseCode = "401", description = "Missing or invalid token", content = [Content()])
@ApiResponse(responseCode = "403", description = "The token lacks system administrator access", content = [Content()])
@CrossOrigin
@RestController
@RequestMapping("/admin")
open class AdminController(private val catalogService: OrganizationCatalogService, private val endpointPermissions: EndpointPermissions) {
    @Operation(summary = "Update state organizations and the organizations directly below them")
    @PostMapping("/update/stat", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun updateSTAT(@AuthenticationPrincipal jwt: Jwt): ResponseEntity<Any> = if (endpointPermissions.hasAdminPermission(jwt)) {
        catalogService.updateSTAT()
        ResponseEntity(HttpStatus.OK)
    } else {
        ResponseEntity(HttpStatus.FORBIDDEN)
    }

    @Operation(summary = "Update county organizations")
    @PostMapping("/update/fylk", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun updateFYLK(@AuthenticationPrincipal jwt: Jwt): ResponseEntity<Any> = if (endpointPermissions.hasAdminPermission(jwt)) {
        catalogService.updateFYLK()
        ResponseEntity(HttpStatus.OK)
    } else {
        ResponseEntity(HttpStatus.FORBIDDEN)
    }

    @Operation(summary = "Update municipality organizations")
    @PostMapping("/update/komm", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun updateKOMM(@AuthenticationPrincipal jwt: Jwt): ResponseEntity<Any> = if (endpointPermissions.hasAdminPermission(jwt)) {
        catalogService.updateKOMM()
        ResponseEntity(HttpStatus.OK)
    } else {
        ResponseEntity(HttpStatus.FORBIDDEN)
    }
}
