package com.zonasegura.zona_segura_api;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Cada escenario crea sus propios registros y revierte la transacción completa. */
@EnabledIfEnvironmentVariable(named="ZONA_SQLSERVER_CHECKS",matches="true")
class UnidadesSqlServerTests {
    private JdbcTemplate db;
    private TransactionTemplate tx;
    private OperacionesService service;
    private AuthService auth;

    @BeforeEach void setup(){
        var source=new DriverManagerDataSource(System.getenv().getOrDefault("ZONA_SQLSERVER_JDBC","jdbc:sqlserver://MateoMS;databaseName=ZonaSegura;integratedSecurity=true;authenticationScheme=NativeAuthentication;encrypt=true;trustServerCertificate=true"));
        db=new JdbcTemplate(source);tx=new TransactionTemplate(new JdbcTransactionManager(source));
        auth=mock(AuthService.class);service=new OperacionesService(db,auth);
    }
    private int count(String sql,Object...args){return db.queryForObject(sql,Integer.class,args);}
    private int user(String role){
        int id=db.queryForObject("INSERT dbo.Usuarios(nombre,correo,password_hash) OUTPUT INSERTED.id_usuario VALUES(N'Prueba temporal unidades',?,N'fixture-sin-password-real')",Integer.class,UUID.randomUUID()+"@example.invalid");
        db.update("INSERT dbo.UsuarioRoles(id_usuario,id_rol) SELECT ?,id_rol FROM dbo.Roles WHERE nombre=?",id,role);
        return id;
    }
    private int unit(){return db.queryForObject("INSERT dbo.UnidadesOperativas(nombre) OUTPUT INSERTED.id_unidad VALUES(N'Prueba temporal unidades')",Integer.class);}
    private void scenario(Consumer<Fixture> check){tx.executeWithoutResult(status->{try{
        int actor=user("PERSONAL_ALCALDIA");db.update("INSERT dbo.PersonalAlcaldia(id_usuario,cargo,rol_acceso) VALUES(?,N'Prueba',N'GESTION')",actor);
        when(auth.profile("municipal")).thenReturn(new AuthService.Profile(actor,"Prueba",List.of("PERSONAL_ALCALDIA"),0));
        int first=unit(),second=unit(),operator=user("UNIDAD_OPERATIVA");
        when(auth.profile("operativo")).thenReturn(new AuthService.Profile(operator,"Prueba operativa",List.of("UNIDAD_OPERATIVA"),0));
        db.update("INSERT dbo.MiembrosUnidad(id_usuario,id_unidad) VALUES(?,?)",operator,first);
        int resource=db.queryForObject("INSERT dbo.RecursosPreventivos(nombre,tipo,id_unidad,disponible,activo) OUTPUT INSERTED.id_recurso VALUES(N'Prueba temporal recurso',N'PATRULLA',?,1,1)",Integer.class,first);
        check.accept(new Fixture(actor,first,second,operator,resource));
    }finally{status.setRollbackOnly();}});}
    private record Fixture(int actor,int first,int second,int operator,int resource){}
    private record OrderFixture(int id,int report,String request){}
    private OrderFixture order(Fixture f,String state){
        int citizen=user("CIUDADANO");db.update("INSERT dbo.Ciudadanos(id_usuario) VALUES(?)",citizen);
        int gps=db.queryForObject("INSERT dbo.UbicacionesGPS(latitud,longitud) OUTPUT INSERTED.id_ubicacion VALUES(-17.7833,-63.1821)",Integer.class);
        int type=db.queryForObject("SELECT TOP (1) id_tipo FROM dbo.TiposIncidente WHERE activo=1 ORDER BY id_tipo",Integer.class);
        int report=db.queryForObject("INSERT dbo.Reportes(id_ciudadano,id_tipo,id_ubicacion,descripcion,estado) OUTPUT INSERTED.id_reporte VALUES(?,?,?,N'Reporte temporal de prueba',?)",Integer.class,citizen,type,gps,state.equals("ATENDIDA")?"ATENDIDO":"EN_ATENCION");
        String request=UUID.randomUUID().toString();
        int id=db.queryForObject("INSERT dbo.OrdenesIntervencion(id_reporte,id_personal,id_recurso,id_unidad,estado_atencion,tipo_orden,instrucciones,solicitud_id,resultado) OUTPUT INSERTED.id_orden VALUES(?,?,?,?,?,N'PATRULLAJE',N'Instrucciones de prueba',?,?)",Integer.class,report,f.actor,f.resource,f.first,state,request,state.equals("ATENDIDA")?"Atención de prueba finalizada":null);
        db.update("INSERT dbo.AvisosOrden(id_orden,id_unidad) VALUES(?,?)",id,f.first);
        if(state.equals("ATENDIDA"))db.update("UPDATE dbo.OrdenesIntervencion SET fecha_cierre=SYSUTCDATETIME(),id_usuario_cierre=? WHERE id_orden=?",f.operator,id);
        db.update("UPDATE dbo.RecursosPreventivos SET disponible=? WHERE id_recurso=?",state.equals("ATENDIDA"),f.resource);
        return new OrderFixture(id,report,request);
    }

    @Test void deleteDetachesUsersAndResourcesButPreservesClosedHistory(){scenario(f->{
        var history=order(f,"ATENDIDA");
        service.deleteUnit("municipal",f.first);
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE id_unidad=?",f.first));
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.RecursosPreventivos WHERE id_recurso=? AND (activo=1 OR disponible=1)",f.resource));
        assertTrue(service.units("municipal").stream().noneMatch(u->u.id()==f.first));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.Usuarios WHERE id_usuario=? AND activo=1",f.operator));
        assertTrue(service.orders("municipal",false).stream().anyMatch(o->o.id()==history.id));
        service.deleteUnit("municipal",f.first);
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.OrdenesIntervencion WHERE id_orden=?",history.id));
        var replay=service.assign("municipal",new OperacionesService.Asignacion(history.report,f.resource,"PATRULLAJE","Instrucciones de prueba",history.request));
        assertEquals(history.id,replay.id());assertEquals("ATENDIDA",replay.estadoOrden());
    });}

    @Test void activeOrderBlocksUnitDeletionWithoutChangingAssociations(){scenario(f->{
        order(f,"ASIGNADA");
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.deleteUnit("municipal",f.first)).getStatusCode());
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.UnidadesOperativas WHERE id_unidad=? AND activo=1",f.first));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE id_unidad=?",f.first));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.RecursosPreventivos WHERE id_recurso=? AND activo=1",f.resource));
    });}

    @Test void removeLeavesTheAccountAndRoleAvailableForReassignment(){scenario(f->{
        service.removeMember("municipal",f.first,f.operator);
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE id_usuario=?",f.operator));
        assertEquals(HttpStatus.FORBIDDEN,assertThrows(ResponseStatusException.class,()->service.orders("operativo",true)).getStatusCode());
        assertTrue(service.operationalUsers("municipal").stream().anyMatch(u->u.id()==f.operator&&u.unidadId()==null));
        service.member("municipal",f.second,new OperacionesService.Miembro(f.operator));
        assertEquals(f.second,count("SELECT id_unidad FROM dbo.MiembrosUnidad WHERE id_usuario=?",f.operator));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->service.removeMember("municipal",f.first,f.operator)).getStatusCode());
        assertEquals(f.second,count("SELECT id_unidad FROM dbo.MiembrosUnidad WHERE id_usuario=?",f.operator));
    });}

    @Test void lastOperatorCannotBeRemovedOrMovedUntilAReplacementExists(){scenario(f->{
        order(f,"ASIGNADA");
        int inactive=user("UNIDAD_OPERATIVA");db.update("INSERT dbo.MiembrosUnidad(id_usuario,id_unidad) VALUES(?,?)",inactive,f.first);db.update("UPDATE dbo.Usuarios SET activo=0 WHERE id_usuario=?",inactive);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.removeMember("municipal",f.first,f.operator)).getStatusCode());
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.member("municipal",f.second,new OperacionesService.Miembro(f.operator))).getStatusCode());
        int replacement=user("UNIDAD_OPERATIVA");service.member("municipal",f.first,new OperacionesService.Miembro(replacement));
        service.removeMember("municipal",f.first,f.operator);
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE id_unidad=? AND id_usuario=?",f.first,replacement));
    });}

    @Test void inactiveMembersAreListedAndCanBeDetached(){scenario(f->{
        db.update("UPDATE dbo.Usuarios SET activo=0 WHERE id_usuario=?",f.operator);
        var unit=service.units("municipal").stream().filter(u->u.id()==f.first).findFirst().orElseThrow();
        assertTrue(unit.miembros().stream().anyMatch(u->u.id()==f.operator));
        assertTrue(service.operationalUsers("municipal").stream().noneMatch(u->u.id()==f.operator));
        service.removeMember("municipal",f.first,f.operator);
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.MiembrosUnidad WHERE id_usuario=?",f.operator));
    });}

    private AdministracionService administrator(){
        int id=user("ADMINISTRADOR");db.update("INSERT dbo.Administradores(id_usuario,nivel_acceso) VALUES(?,N'GESTION')",id);
        when(auth.profile("admin")).thenReturn(new AuthService.Profile(id,"Administrador de prueba",List.of("ADMINISTRADOR"),0));
        return new AdministracionService(db,auth,new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4));
    }
    private record ReportFixture(int id,int author,int type,String client){}
    private ReportFixture report(String state){
        int author=user("CIUDADANO");db.update("INSERT dbo.Ciudadanos(id_usuario) VALUES(?)",author);
        int type=db.queryForObject("INSERT dbo.TiposIncidente(nombre) OUTPUT INSERTED.id_tipo VALUES(?)",Integer.class,"Prueba temporal "+UUID.randomUUID());
        int gps=db.queryForObject("INSERT dbo.UbicacionesGPS(latitud,longitud) OUTPUT INSERTED.id_ubicacion VALUES(-17.7833,-63.1821)",Integer.class);
        String client=UUID.randomUUID().toString();
        int id=db.queryForObject("INSERT dbo.Reportes(id_ciudadano,id_tipo,id_ubicacion,descripcion,estado,id_cliente) OUTPUT INSERTED.id_reporte VALUES(?,?,?,N'Reporte temporal de prueba',?,?)",Integer.class,author,type,gps,state,client);
        when(auth.profile("citizen")).thenReturn(new AuthService.Profile(author,"Autor de prueba",List.of("CIUDADANO"),author));
        return new ReportFixture(id,author,type,client);
    }

    @Test void anEmptyUnitNeedsAnEnabledOperatorBeforeReceivingNewOrders(){scenario(f->{
        var report=report("VALIDADO");String request=UUID.randomUUID().toString();
        service.removeMember("municipal",f.first,f.operator);
        var assignment=new OperacionesService.Asignacion(report.id,f.resource,"PATRULLAJE","Instrucciones de prueba",request);
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->service.assign("municipal",assignment)).getStatusCode());
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.OrdenesIntervencion WHERE id_reporte=?",report.id));
        service.member("municipal",f.first,new OperacionesService.Miembro(f.operator));
        assertEquals("ASIGNADA",service.assign("municipal",assignment).estadoOrden());
    });}

    @Test void administratorDeletionIsAuditedAndHidesTheReportAcrossAllPublicViews(){scenario(f->{
        var report=report("VALIDADO");var admin=administrator();
        var reports=new ReportesService(db,auth,mock(TerritorioService.class));
        var map=new MapaService(db,auth);
        var panel=new PanelController(db,auth);
        var jwt=org.springframework.security.oauth2.jwt.Jwt.withTokenValue("fixture").header("alg","none").subject("admin").build();
        assertEquals(1,map.summary("citizen",null,null,null,null,7,report.type).totalReportes());
        assertTrue(panel.panel(jwt,null,null,report.type,null,null,null,null,null,null).reportes().stream().anyMatch(r->r.id()==report.id));
        admin.deleteReport("admin",report.id,new AdministracionService.EliminarReporte("Reporte duplicado revisado",report.id));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.Reportes WHERE id_reporte=?",report.id));
        assertTrue(reports.list("citizen").isEmpty());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->reports.get("citizen",report.id)).getStatusCode());
        assertEquals(0,map.summary("citizen",null,null,null,null,7,report.type).totalReportes());
        assertTrue(panel.panel(jwt,null,null,report.type,null,null,null,null,null,null).reportes().isEmpty());
        assertTrue(admin.reports("admin").stream().noneMatch(r->r.id()==report.id));
        assertTrue(service.cases("municipal").stream().noneMatch(r->r.id()==report.id));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.AuditoriaAdministrativa WHERE accion='REPORTE_ELIMINADO' AND objetivo_id=? AND motivo=N'Reporte duplicado revisado'",report.id));
        admin.deleteReport("admin",report.id,new AdministracionService.EliminarReporte("Segundo intento de eliminación",report.id));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.AuditoriaAdministrativa WHERE accion='REPORTE_ELIMINADO' AND objetivo_id=?",report.id));
        var input=new ReportesService.Entrada("Reporte temporal de prueba",report.type,null,new java.math.BigDecimal("-17.7833"),new java.math.BigDecimal("-63.1821"));
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->reports.create("citizen",input,report.client)).getStatusCode());
    });}

    @Test void deletedPendingReportsCannotBeVotedVerifiedOrAssigned(){scenario(f->{
        var report=report("PENDIENTE_VALIDACION");var admin=administrator();
        int voter=user("CIUDADANO");db.update("INSERT dbo.Ciudadanos(id_usuario) VALUES(?)",voter);
        when(auth.profile("voter")).thenReturn(new AuthService.Profile(voter,"Vecino",List.of("CIUDADANO"),voter));
        var validation=new VerificacionService(db,auth);
        assertTrue(validation.nearby("voter",-17.7833,-63.1821,500).stream().anyMatch(r->r.id()==report.id));
        admin.deleteReport("admin",report.id,new AdministracionService.EliminarReporte("Eliminación revisada de prueba",report.id));
        assertTrue(validation.nearby("voter",-17.7833,-63.1821,500).stream().noneMatch(r->r.id()==report.id));
        assertTrue(validation.administrativeReports("admin").stream().noneMatch(r->r.id()==report.id));
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->validation.vote("voter",report.id,new VerificacionService.Voto(true,-17.7833,-63.1821))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->validation.verify("admin",report.id,new VerificacionService.Verificacion(true,"Revisión institucional de prueba"))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->admin.reject("admin",report.id,new AdministracionService.Motivo("Revisión posterior de prueba"))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND,assertThrows(ResponseStatusException.class,()->service.assign("municipal",new OperacionesService.Asignacion(report.id,f.resource,"PATRULLAJE","Instrucciones de prueba",UUID.randomUUID().toString()))).getStatusCode());
    });}

    @Test void activeOrdersBlockReportDeletionAndClosedHistorySurvivesDeletion(){scenario(f->{
        var order=order(f,"ASIGNADA");var admin=administrator();
        assertEquals(HttpStatus.CONFLICT,assertThrows(ResponseStatusException.class,()->admin.deleteReport("admin",order.report,new AdministracionService.EliminarReporte("Eliminación revisada de prueba",order.report))).getStatusCode());
        assertEquals(0,count("SELECT COUNT(*) FROM dbo.AuditoriaAdministrativa WHERE accion='REPORTE_ELIMINADO' AND objetivo_id=?",order.report));
        service.close("operativo",order.id,new OperacionesService.Cierre("Atención temporal finalizada"));
        int voter=user("CIUDADANO");db.update("INSERT dbo.Ciudadanos(id_usuario) VALUES(?)",voter);
        db.update("INSERT dbo.ValidacionesComunitarias(id_reporte,id_ciudadano,tipo_voto) VALUES(?,?,1)",order.report,voter);
        db.update("INSERT dbo.VerificacionesInstitucionales(id_reporte,id_personal,confirma,motivo) VALUES(?,?,1,N'Revisión histórica de prueba')",order.report,f.actor);
        admin.deleteReport("admin",order.report,new AdministracionService.EliminarReporte("Eliminación revisada de prueba",order.report));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.ValidacionesComunitarias WHERE id_reporte=?",order.report));
        assertEquals(1,count("SELECT COUNT(*) FROM dbo.VerificacionesInstitucionales WHERE id_reporte=?",order.report));
        assertEquals("ATENDIDA",service.orders("municipal",false).stream().filter(o->o.id()==order.id).findFirst().orElseThrow().estadoOrden());
    });}
}
