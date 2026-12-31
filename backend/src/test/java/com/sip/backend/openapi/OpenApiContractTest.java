package com.sip.backend.openapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    void publishesActualBackendRoutesAndSecuritySchemes() throws Exception {
        MvcResult openApiResult = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("AWARESPAN Backend API"))
                .andReturn();

        Path contractPath = Path.of("build", "openapi", "openapi.json");
        Files.createDirectories(contractPath.getParent());
        Files.writeString(contractPath, openApiResult.getResponse().getContentAsString(), StandardCharsets.UTF_8);

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/dashboard'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dashboard'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/sync'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/sync'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/incidents/{id}/verify'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/nodes'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/nodes'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/autopilot/policy'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/autopilot/policy'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/image'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/image'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/video'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/video'].post.security[0].nodeToken").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/audio'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/audio'].post.security[0].nodeToken").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/thumbnail'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/thumbnail'].post.security[0].nodeToken").exists())
                .andExpect(jsonPath("$.components.schemas.DashboardDto").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth").exists())
                .andExpect(jsonPath("$.components.securitySchemes.nodeProvisioningToken").exists())
                .andExpect(jsonPath("$.components.securitySchemes.nodeId").exists())
                .andExpect(jsonPath("$.components.securitySchemes.deviceSecret").exists())
                .andExpect(jsonPath("$.components.securitySchemes.nodeToken").exists());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void advertisesImplementedEvidenceRoutesAndOmitsUnimplementedDatasetRoutes() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/video'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/audio'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/evidence/{incidentId}/thumbnail'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/dataset/stats']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/dataset/export']").doesNotExist());
    }

    @Test
    void protectsMediaUploadFromAnonymousCommandDispatch() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "sample.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mockMvc.perform(multipart("/api/v1/media/upload").file(file)
                        .param("nodeId", "untrusted-node").param("mediaType", "IMAGE"))
                .andExpect(result -> {
                    int responseStatus = result.getResponse().getStatus();
                    assertTrue(responseStatus == 401 || responseStatus == 403,
                            "Anonymous media upload must be rejected; actual status was " + responseStatus);
                });
    }

    @Test
    void protectsOpenApiDocumentWithAuthentication() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(result -> {
                    int responseStatus = result.getResponse().getStatus();
                    assertTrue(responseStatus == 401 || responseStatus == 403,
                            "OpenAPI must reject unauthenticated requests; actual status was " + responseStatus);
                });
    }
}
