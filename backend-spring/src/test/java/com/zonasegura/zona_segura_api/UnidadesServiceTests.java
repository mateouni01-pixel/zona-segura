package com.zonasegura.zona_segura_api;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class UnidadesServiceTests {
    private JdbcTemplate db;
    private AuthService auth;
    private OperacionesService service;

    @BeforeEach void setup(){
        db=mock(JdbcTemplate.class);auth=mock(AuthService.class);service=new OperacionesService(db,auth);
        when(auth.profile("municipal")).thenReturn(new AuthService.Profile(9,"Alcaldía",List.of("PERSONAL_ALCALDIA"),0));
        when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        when(db.queryForObject(contains("PersonalAlcaldia"),eq(Integer.class),eq(9))).thenReturn(1);
        doReturn(List.of(true)).when(db).query(startsWith("SELECT activo FROM dbo.UnidadesOperativas"),any(RowMapper.class),any(Object[].class));
        doReturn(List.of(41)).when(db).query(startsWith("SELECT id_usuario FROM dbo.Usuarios WITH"),any(RowMapper.class),eq(41));
        when(db.queryForObject(startsWith("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE"),eq(Integer.class),eq(10),eq(41))).thenReturn(1);
    }

    @Test void rejectsOtherRolesBeforeAccessingUnits(){
        for(String role:List.of("CIUDADANO","ADMINISTRADOR","UNIDAD_OPERATIVA")){
            when(auth.profile("other")).thenReturn(new AuthService.Profile(42,"Otra cuenta",List.of(role),0));
            assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,()->service.deleteUnit("other",10)).getStatusCode());
            assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,()->service.removeMember("other",10,41)).getStatusCode());
        }
        verifyNoInteractions(db);
    }

    @Test void removalOnlyDetachesTheRequestedMembership(){
        service.removeMember("municipal",10,41);
        verify(db).update("DELETE FROM dbo.MiembrosUnidad WHERE id_unidad=? AND id_usuario=?",10,41);
        verify(db,never()).update(contains("dbo.Usuarios"),any(Object[].class));
        verify(db,never()).update(contains("dbo.UsuarioRoles"),any(Object[].class));
    }

    @Test void rejectsMembershipFromAnotherUnit(){
        when(db.queryForObject(startsWith("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE"),eq(Integer.class),eq(10),eq(41))).thenReturn(0);
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->service.removeMember("municipal",10,41)).getStatusCode());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    private void activeOrder(){when(db.queryForObject(contains("FROM dbo.OrdenesIntervencion WHERE id_unidad=?"),eq(Integer.class),eq(10))).thenReturn(1);}

    @Test void cannotRemoveLastEnabledOperatorWithActiveOrders(){
        activeOrder();
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.removeMember("municipal",10,41)).getStatusCode());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void allowsRemovalWhenAnotherEnabledOperatorRemains(){
        activeOrder();
        when(db.queryForObject(startsWith("SELECT COUNT(*) FROM dbo.MiembrosUnidad m JOIN dbo.Usuarios"),eq(Integer.class),eq(10),eq(41))).thenReturn(1);
        service.removeMember("municipal",10,41);
        verify(db).update("DELETE FROM dbo.MiembrosUnidad WHERE id_unidad=? AND id_usuario=?",10,41);
    }

    @Test void deletionKeepsHistoryAndDisablesResources(){
        service.deleteUnit("municipal",10);
        verify(db).update("UPDATE dbo.RecursosPreventivos SET activo=0,disponible=0 WHERE id_unidad=?",10);
        verify(db).update("DELETE FROM dbo.MiembrosUnidad WHERE id_unidad=?",10);
        verify(db).update("UPDATE dbo.UnidadesOperativas SET activo=0 WHERE id_unidad=?",10);
        verify(db,never()).update(contains("DELETE FROM dbo.UnidadesOperativas"),any(Object[].class));
        verify(db,never()).update(contains("dbo.OrdenesIntervencion"),any(Object[].class));
    }

    @Test void activeOrdersPreventDeletionBeforeAnyWrite(){
        activeOrder();
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.deleteUnit("municipal",10)).getStatusCode());
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void movingTheLastOperatorCannotBypassRemovalGuard(){
        activeOrder();
        doReturn(List.of(10)).when(db).query(startsWith("SELECT id_unidad FROM dbo.MiembrosUnidad"),any(RowMapper.class),eq(41));
        when(db.queryForObject(contains("FROM dbo.Usuarios u JOIN dbo.UsuarioRoles"),eq(Integer.class),eq(41))).thenReturn(1);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.member("municipal",20,new OperacionesService.Miembro(41))).getStatusCode());
        var ordered=inOrder(db);
        ordered.verify(db).query(startsWith("SELECT activo FROM dbo.UnidadesOperativas"),any(RowMapper.class),eq(10));
        ordered.verify(db).query(startsWith("SELECT activo FROM dbo.UnidadesOperativas"),any(RowMapper.class),eq(20));
        verify(db,never()).update(anyString(),any(Object[].class));
    }

    @Test void missingUnitIsNotSilentlyDeleted(){
        doReturn(List.of()).when(db).query(startsWith("SELECT activo FROM dbo.UnidadesOperativas"),any(RowMapper.class),eq(99));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->service.deleteUnit("municipal",99)).getStatusCode());
        verify(db,never()).update(anyString(),any(Object[].class));
    }
}
