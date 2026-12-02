package com.serv.features;

import com.serv.database.entities.Admin;
import com.serv.database.entities.GeographicZone;
import com.serv.database.entities.Service;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admins cannot create (or rename into) a service or a region that already exists. */
class AdminDuplicateNamesTest extends IntegrationTest {

    private Admin admin;

    @BeforeEach
    void setUp() {
        admin = createAdmin("admin@venus.test");
    }

    private ResultActions saveService(Integer id, String name) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        body.put("name", name);
        return mvc.perform(post("/admin/service").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private ResultActions saveZone(Integer id, String name, Integer parentId) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("id", id);
        body.put("name", name);
        body.put("parentId", parentId);
        return mvc.perform(post("/admin/region").header("Authorization", bearer(admin))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private Service service(String name) {
        Service s = new Service();
        s.setName(name);
        return serviceRepository.save(s);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Fetish", "fetish", "  FETISH  "})
    @DisplayName("A service name already taken (whatever the case or spaces) is refused with 409")
    void duplicateService(String name) throws Exception {
        service("Fetish");
        saveService(null, name).andExpect(status().isConflict());
        assertThat(serviceRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Renaming a service into another's name is refused; changing only its case is allowed")
    void renameService() throws Exception {
        Service fetish = service("Fetish");
        service("BDSM");
        saveService(fetish.getId(), "bdsm").andExpect(status().isConflict());
        saveService(fetish.getId(), "FETISH").andExpect(status().isOk());
        saveService(null, "Massage").andExpect(status().isOk());
    }

    @Test
    @DisplayName("A region name is unique under the same parent, whatever the case; other parents may reuse it")
    void duplicateZone() throws Exception {
        GeographicZone paris = zoneRepository.save(new GeographicZone("Paris", null));
        GeographicZone lyon = zoneRepository.save(new GeographicZone("Lyon", null));
        zoneRepository.save(new GeographicZone("Centre", paris));

        saveZone(null, "paris", null).andExpect(status().isConflict());
        saveZone(null, " CENTRE ", paris.getId()).andExpect(status().isConflict());
        saveZone(null, "Centre", lyon.getId()).andExpect(status().isOk());
        saveZone(null, "Centre", null).andExpect(status().isOk());
        assertThat(zoneRepository.count()).isEqualTo(5);
    }

    @Test
    @DisplayName("Renaming or moving a region onto an existing one is refused")
    void renameOrMoveZone() throws Exception {
        GeographicZone paris = zoneRepository.save(new GeographicZone("Paris", null));
        GeographicZone lyon = zoneRepository.save(new GeographicZone("Lyon", null));
        GeographicZone centreParis = zoneRepository.save(new GeographicZone("Centre", paris));
        zoneRepository.save(new GeographicZone("Centre", lyon));

        saveZone(lyon.getId(), "PARIS", null).andExpect(status().isConflict());
        saveZone(centreParis.getId(), "Centre", lyon.getId()).andExpect(status().isConflict());
        saveZone(centreParis.getId(), "centre", paris.getId()).andExpect(status().isOk());
        assertThat(zoneRepository.findById(lyon.getId()).orElseThrow().getName()).isEqualTo("Lyon");
    }
}
