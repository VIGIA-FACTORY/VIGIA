package ec.edu.uce.vigia.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.edu.uce.vigia.community.adapter.out.persistence.OutboxEntity;
import ec.edu.uce.vigia.community.adapter.out.persistence.OutboxJpaRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Registers a person and a vehicle through the API against a real PostgreSQL: Flyway schema, JPA adapters,
 * unique constraints and the outbox rows written in the same transaction (ADR-006). The relay is off.
 */
@Tag("integration")
@SpringBootTest(properties = "vigia.outbox.relay.enabled=false")
@AutoConfigureMockMvc
@Testcontainers
class CommunityApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OutboxJpaRepository outbox;

    @Autowired
    private JsonMapper json;

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON);
    }

    @Test
    void registersAPersonAndAVehicleAndStoresTheirEvents() throws Exception {
        String person = mvc.perform(asAdmin(post("/v1/people"))
                        .content("{\"documentNumber\":\"1712345678\",\"firstName\":\"Ana\","
                                + "\"lastName\":\"Pérez\",\"email\":\"ana@uce.edu.ec\",\"memberType\":\"STUDENT\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String ownerId = json.readTree(person).get("id").asString();

        mvc.perform(asAdmin(post("/v1/vehicles"))
                        .content("{\"plate\":\"pba1234\",\"ownerId\":\"" + ownerId + "\",\"brand\":\"Kia\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plate").value("PBA-1234"));

        mvc.perform(asAdmin(post("/v1/vehicles")).content("{\"plate\":\"PBA-1234\",\"ownerId\":\"" + ownerId + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_PLATE"));

        mvc.perform(get("/v1/vehicles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_GUARD"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].plate").value("PBA-1234"));
        mvc.perform(get("/v1/people").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_SUPERVISOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentNumber").value("1712345678"));

        assertThat(outbox.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc())
                .extracting(OutboxEntity::getEventType)
                .containsExactly("PersonRegistered", "VehicleRegistered");
        JsonNode envelope = json.readTree(
                outbox.findTop50ByPublishedAtIsNullOrderByCreatedAtAsc().get(0).getPayload());
        assertThat(envelope.get("type").asString()).isEqualTo("ec.edu.uce.vigia.community.PersonRegistered");
        assertThat(envelope.get("data").get("documentNumber").asString()).isEqualTo("1712345678");
    }

    @Test
    void rejectsAVehicleOfAnUnknownOwnerAndAnInvalidPlate() throws Exception {
        mvc.perform(asAdmin(post("/v1/vehicles"))
                        .content("{\"plate\":\"GYE-123\",\"ownerId\":\"00000000-0000-0000-0000-000000000000\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("OWNER_NOT_FOUND"));
        mvc.perform(asAdmin(post("/v1/vehicles"))
                        .content("{\"plate\":\"12\",\"ownerId\":\"00000000-0000-0000-0000-000000000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLATE"));
    }
}
