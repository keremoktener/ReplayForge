package dev.replayforge;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApiTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;

  @Test
  void invalidScenarioIsRejected() throws Exception {
    mvc.perform(post("/api/runs").contentType("application/json").content("{}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void steppingAndResetPreserveOriginal() throws Exception {
    var json = mapper.writeValueAsString(Scenario.demos().getFirst());
    var response =
        mvc.perform(post("/api/runs").contentType("application/json").content(json))
            .andExpect(status().isOk())
            .andReturn();
    var path =
        "/api/runs/" + mapper.readValue(response.getResponse().getContentAsString(), String.class);
    mvc.perform(post(path + "/control/step")).andExpect(status().isOk());
    mvc.perform(post(path + "/control/reset")).andExpect(status().isOk());
    mvc.perform(get(path))
        .andExpect(jsonPath("$.operations[0].type").value("PUBLISH"))
        .andExpect(jsonPath("$.summary.steps").value(1));
    mvc.perform(post(path + "/replay")).andExpect(jsonPath("$.actual[0].sequence").value(1));
  }
}
