package com.zonasegura.zona_segura_api;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class VerificacionSecurityTests {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private AuthService auth;

    @BeforeEach
    void prepare() {
        context=new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().getSystemProperties().put("zona.jwt.secret","AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        context.register(TestConfig.class);context.refresh();
        auth=context.getBean(AuthService.class);
        mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean(FilterChainProxy.class)).build();
        clearInvocations(context.getBean(JdbcTemplate.class));
    }
    @AfterEach void close(){context.close();System.clearProperty("zona.jwt.secret");}

    private String token(String role) {
        when(auth.profile("1")).thenReturn(new AuthService.Profile(1,"Cuenta",List.of(role),0));
        var claims=JwtClaimsSet.builder().issuer("zona-segura-api").audience(List.of("zona-segura-android")).subject("1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).claim("roles",List.of(role)).build();
        return "Bearer "+context.getBean(JwtEncoder.class).encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue();
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/admin/reportes-verificacion","/api/alcaldia/reportes-verificacion"})
    void bothListRoutesRequireAdministrator(String path)throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization",token("PERSONAL_ALCALDIA"))).andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization",token("ADMINISTRADOR"))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/admin/reportes/10/verificacion","/api/alcaldia/reportes/10/verificacion"})
    void bothDecisionRoutesRejectMunicipalRoleAndAcceptAdministrator(String path)throws Exception {
        String body="{\"confirma\":true,\"motivo\":\"Revisión administrativa fundamentada\"}";
        mvc.perform(post(path).contentType("application/json").content(body).header("Authorization",token("PERSONAL_ALCALDIA"))).andExpect(status().isForbidden());
        mvc.perform(post(path).contentType("application/json").content(body).header("Authorization",token("ADMINISTRADOR"))).andExpect(status().isOk());
    }

    @Test
    void tokenDoesNotKeepRevokedAdministratorPermission()throws Exception {
        String previousToken=token("ADMINISTRADOR");
        when(auth.profile("1")).thenReturn(new AuthService.Profile(1,"Cuenta",List.of("PERSONAL_ALCALDIA"),0));
        mvc.perform(get("/api/admin/reportes-verificacion").header("Authorization",previousToken)).andExpect(status().isForbidden());
        mvc.perform(post("/api/alcaldia/reportes/10/verificacion").contentType("application/json")
                .content("{\"confirma\":true,\"motivo\":\"Revisión administrativa fundamentada\"}").header("Authorization",previousToken)).andExpect(status().isForbidden());
    }

    @Configuration @EnableWebMvc @EnableWebSecurity @Import(SecurityConfig.class)
    static class TestConfig {
        @Bean AuthService authService(){return mock(AuthService.class);}
        @Bean VerificacionService verificacionService(){return mock(VerificacionService.class);}
        @Bean VerificacionController verificacionController(VerificacionService service){return new VerificacionController(service);}
        @Bean AdministracionService administracionService(){return mock(AdministracionService.class);}
        @Bean AdminController adminController(AdministracionService service){return new AdminController(service);}
        @Bean JdbcTemplate jdbcTemplate(){return mock(JdbcTemplate.class);}
        @Bean PanelController panelController(JdbcTemplate db,AuthService auth){return new PanelController(db,auth);}
        @Bean OperacionesService operacionesService(JdbcTemplate db,AuthService auth){return new OperacionesService(db,auth);}
        @Bean OperacionesController operacionesController(OperacionesService service){return new OperacionesController(service);}
    }

    @Test void unitRemovalRoutesRejectAnonymousAndOtherRoles()throws Exception {
        for(String path:List.of("/api/unidades/10","/api/unidades/10/miembros/41")){
            mvc.perform(delete(path)).andExpect(status().isUnauthorized());
            for(String role:List.of("CIUDADANO","ADMINISTRADOR","UNIDAD_OPERATIVA"))
                mvc.perform(delete(path).header("Authorization",token(role))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(context.getBean(JdbcTemplate.class));
    }

    @Test void unitRemovalChecksTheCurrentRoleEvenWithOldMunicipalToken()throws Exception {
        String previousToken=token("PERSONAL_ALCALDIA");
        when(auth.profile("1")).thenReturn(new AuthService.Profile(1,"Cuenta",List.of("CIUDADANO"),1));
        mvc.perform(delete("/api/unidades/10").header("Authorization",previousToken)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/unidades/10/miembros/41").header("Authorization",previousToken)).andExpect(status().isForbidden());
    }

    @Test void onlyAdministratorCanDeleteReportsWithReasonAndConfirmation()throws Exception {
        String path="/api/admin/reportes/10",body="{\"motivo\":\"Reporte duplicado revisado\",\"confirmacionId\":10}";
        mvc.perform(delete(path).contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        for(String role:List.of("CIUDADANO","PERSONAL_ALCALDIA","UNIDAD_OPERATIVA"))
            mvc.perform(delete(path).contentType("application/json").content(body).header("Authorization",token(role))).andExpect(status().isForbidden());
        var service=context.getBean(AdministracionService.class);verify(service,never()).deleteReport(anyString(),anyInt(),any());
        mvc.perform(delete(path).contentType("application/json").content(body).header("Authorization",token("ADMINISTRADOR"))).andExpect(status().isNoContent());
        verify(service).deleteReport("1",10,new AdministracionService.EliminarReporte("Reporte duplicado revisado",10));
    }

    @Test void reportDeletionRejectsRevokedAdministratorRole()throws Exception {
        String previousToken=token("ADMINISTRADOR");
        when(auth.profile("1")).thenReturn(new AuthService.Profile(1,"Cuenta",List.of("CIUDADANO"),1));
        mvc.perform(delete("/api/admin/reportes/10").contentType("application/json").content("{\"motivo\":\"Reporte duplicado revisado\",\"confirmacionId\":10}")
                .header("Authorization",previousToken)).andExpect(status().isForbidden());
        verify(context.getBean(AdministracionService.class),never()).deleteReport(anyString(),anyInt(),any());
    }

    private JdbcTemplate preparePanel(){
        var db=context.getBean(JdbcTemplate.class);
        when(db.query(anyString(),ArgumentMatchers.<RowMapper<PanelController.Fila>>any(),any(Object[].class)))
            .thenReturn(List.of(new PanelController.Fila(10,"Incidente de prueba","VALIDADO",OffsetDateTime.now(),1,"Asalto",-17.78,-63.18)));
        when(db.queryForObject(contains("PersonalAlcaldia"),eq(Integer.class),any(Object[].class))).thenReturn(1);
        return db;
    }

    @Test void administratorCanReadDashboardWithoutMunicipalProfile()throws Exception {
        var db=preparePanel();
        mvc.perform(get("/api/admin/panel").header("Authorization",token("ADMINISTRADOR")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.indicadores.total").value(1))
            .andExpect(jsonPath("$.indicadores.validados").value(1)).andExpect(jsonPath("$.reportes[0].id").value(10));
        verify(db,never()).queryForObject(contains("PersonalAlcaldia"),eq(Integer.class),any(Object[].class));
    }

    @Test void administrativeDashboardRejectsOtherRoles()throws Exception {
        mvc.perform(get("/api/admin/panel")).andExpect(status().isUnauthorized());
        for(var role:List.of("CIUDADANO","PERSONAL_ALCALDIA","UNIDAD_OPERATIVA"))
            mvc.perform(get("/api/admin/panel").header("Authorization",token(role))).andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(JdbcTemplate.class));
    }

    @Test void administrativeDashboardChecksCurrentRole()throws Exception {
        var jwt=token("ADMINISTRADOR");
        when(auth.profile("1")).thenReturn(new AuthService.Profile(1,"Cuenta",List.of("CIUDADANO"),1));
        mvc.perform(get("/api/admin/panel").header("Authorization",jwt)).andExpect(status().isForbidden());
    }

    @Test void municipalDashboardKeepsItsRouteAndPermission()throws Exception {
        preparePanel();
        mvc.perform(get("/api/alcaldia/panel").header("Authorization",token("PERSONAL_ALCALDIA"))).andExpect(status().isOk());
        mvc.perform(get("/api/alcaldia/panel").header("Authorization",token("ADMINISTRADOR"))).andExpect(status().isForbidden());
    }

    @Test void administrativeDashboardValidatesBounds()throws Exception {
        mvc.perform(get("/api/admin/panel").param("sur","-17.8").header("Authorization",token("ADMINISTRADOR")))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(context.getBean(JdbcTemplate.class));
    }

    @Test void municipalStaffCanListOperationalIdsAndNames()throws Exception {
        var db=context.getBean(JdbcTemplate.class);
        when(db.queryForObject(contains("PersonalAlcaldia"),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(db.query(anyString(),ArgumentMatchers.<RowMapper<OperacionesService.UsuarioOperativo>>any()))
            .thenReturn(List.of(new OperacionesService.UsuarioOperativo(41,"Ana Operativa",null,null),new OperacionesService.UsuarioOperativo(42,"Luis Operativo",7,"Sector 1")));
        mvc.perform(get("/api/unidades/usuarios-operativos").header("Authorization",token("PERSONAL_ALCALDIA")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(41)).andExpect(jsonPath("$[0].nombre").value("Ana Operativa"))
            .andExpect(jsonPath("$[1].unidadId").value(7)).andExpect(jsonPath("$[1].unidadNombre").value("Sector 1"))
            .andExpect(jsonPath("$[0].correo").doesNotExist()).andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test void operationalDirectoryRequiresMunicipalPermission()throws Exception {
        mvc.perform(get("/api/unidades/usuarios-operativos")).andExpect(status().isUnauthorized());
        for(var role:List.of("CIUDADANO","ADMINISTRADOR","UNIDAD_OPERATIVA"))
            mvc.perform(get("/api/unidades/usuarios-operativos").header("Authorization",token(role))).andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(JdbcTemplate.class));
    }

    @Test void accountDeletionRequiresCurrentAdministrator()throws Exception {
        String body="{\"motivo\":\"Cuenta duplicada de prueba\",\"confirmacionId\":42}";
        mvc.perform(delete("/api/admin/usuarios/42").contentType("application/json").content(body)).andExpect(status().isUnauthorized());
        for(String role:List.of("CIUDADANO","PERSONAL_ALCALDIA","UNIDAD_OPERATIVA"))
            mvc.perform(delete("/api/admin/usuarios/42").contentType("application/json").content(body).header("Authorization",token(role))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/usuarios/42").contentType("application/json").content(body).header("Authorization",token("ADMINISTRADOR"))).andExpect(status().isNoContent());
        verify(context.getBean(AdministracionService.class)).delete("1",42,new AdministracionService.EliminarUsuario("Cuenta duplicada de prueba",42));
    }
}
