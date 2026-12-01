package com.zonasegura.zona_segura_api;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReportesService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final TerritorioService territorio;
    private static final String REPORT_QUERY = "SELECT r.id_reporte, r.descripcion, r.fecha_hora, r.estado, "
            + "r.id_ciudadano, r.id_tipo, t.nombre AS tipo_nombre, u.latitud, u.longitud "
            + "FROM dbo.Reportes r JOIN dbo.TiposIncidente t ON t.id_tipo=r.id_tipo "
            + "JOIN dbo.UbicacionesGPS u ON u.id_ubicacion=r.id_ubicacion ";

    public ReportesService(JdbcTemplate jdbc, AuthService auth,TerritorioService territorio) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.territorio=territorio;
    }

    private int citizen(String subject) {
        var profile = auth.profile(subject);
        if (!profile.roles().contains("CIUDADANO") || profile.ciudadanoId() <= 0)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere una cuenta ciudadana.");
        return profile.ciudadanoId();
    }

    public List<Tipo> types(String subject) {
        auth.profile(subject);
        return jdbc.query("SELECT id_tipo, nombre, activo FROM dbo.TiposIncidente ORDER BY id_tipo",
                (rs, row) -> new Tipo(rs.getInt("id_tipo"), rs.getString("nombre"), rs.getBoolean("activo")));
    }

    public Tipo type(String subject, int id) {
        return types(subject).stream().filter(type -> type.id() == id).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public List<Reporte> list(String subject) {
        int author = citizen(subject);
        return validation(jdbc.query(REPORT_QUERY + "WHERE r.id_ciudadano=? AND "+ReportesVisibles.condition("r")+" ORDER BY r.id_reporte DESC",
                (rs, row) -> mapReport(rs), author));
    }

    public Reporte get(String subject, int id) {
        int author = citizen(subject);
        return find(id, author);
    }

    private Reporte find(int id, int author) {
        var reports = jdbc.query(REPORT_QUERY + "WHERE r.id_reporte=? AND r.id_ciudadano=? AND "+ReportesVisibles.condition("r"),
                (rs, row) -> mapReport(rs), id, author);
        if (reports.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return validation(reports).get(0);
    }

    // Enrich only the reports already authorized for this citizen, in two batch queries.
    private List<Reporte> validation(List<Reporte> reports) {
        if (reports.isEmpty()) return reports;
        if (reports.size() > 1000) {
            List<Reporte> result = new ArrayList<>();
            for (int start = 0; start < reports.size(); start += 1000)
                result.addAll(validation(reports.subList(start, Math.min(start + 1000, reports.size()))));
            return result;
        }
        String slots = reports.stream().map(r -> "?").collect(Collectors.joining(","));
        Object[] ids = reports.stream().map(Reporte::id).toArray();
        Map<Integer,List<String>> names = new HashMap<>();
        jdbc.query("SELECT v.id_reporte,u.nombre FROM dbo.ValidacionesComunitarias v "
                + "JOIN dbo.Usuarios u ON u.id_usuario=v.id_ciudadano WHERE v.tipo_voto=1 "
                + "AND v.id_reporte IN (" + slots + ") ORDER BY v.fecha_hora,v.id_ciudadano",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> names.computeIfAbsent(rs.getInt("id_reporte"), key -> new ArrayList<>()).add(rs.getString("nombre")), ids);
        Map<Integer,VerificacionAdministrador> reviews = new HashMap<>();
        jdbc.query("SELECT i.id_reporte,u.nombre,i.confirma,i.fecha_hora FROM dbo.VerificacionesInstitucionales i "
                + "JOIN dbo.Usuarios u ON u.id_usuario=i.id_personal WHERE i.id_reporte IN (" + slots + ")",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> reviews.put(rs.getInt("id_reporte"),
                        new VerificacionAdministrador(rs.getString("nombre"),rs.getBoolean("confirma"),
                                rs.getTimestamp("fecha_hora").toLocalDateTime().atOffset(ZoneOffset.UTC))), ids);
        return reports.stream().map(r -> {
            List<String> voters = names.getOrDefault(r.id(),List.of());
            var review = reviews.get(r.id());
            String origin = review != null ? "INSTITUCIONAL" : voters.size() >= VerificacionService.CONFIRMACIONES_REQUERIDAS ? "COMUNITARIA" : null;
            return new Reporte(r.id(),r.descripcion(),r.fechaRegistroUtc(),r.estado(),r.ciudadanoId(),r.tipoIncidenteId(),
                    r.tipoIncidenteNombre(),r.latitud(),r.longitud(),voters.size(),VerificacionService.CONFIRMACIONES_REQUERIDAS,
                    voters,origin,review);
        }).toList();
    }

    @Transactional
    public Reporte create(String subject, Entrada input,String key) {
        int author = citizen(subject);
        java.util.UUID clientId=null;
        if(key!=null){try{clientId=java.util.UUID.fromString(key);}catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Idempotency-Key debe ser UUID.");}}
        jdbc.queryForObject("SELECT id_usuario FROM dbo.Usuarios WITH (UPDLOCK,HOLDLOCK) WHERE id_usuario=?",Integer.class,author);
        String description = input.descripcion() == null ? "" : input.descripcion().strip();
        if (description.length() < 10 || description.length() > 2000
                || input.tipoIncidenteId() == null || input.tipoIncidenteId() <= 0
                || !coordinate(input.latitud(), 90) || !coordinate(input.longitud(), 180))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisa descripción, tipo y coordenadas.");
        if (input.ciudadanoId() != null && input.ciudadanoId() != author)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El autor debe corresponder a la sesión.");
        var lat=input.latitud().setScale(6,java.math.RoundingMode.HALF_UP);
        var lng=input.longitud().setScale(6,java.math.RoundingMode.HALF_UP);
        if(clientId!=null){
            var existing=jdbc.query(REPORT_QUERY+"WHERE r.id_ciudadano=? AND r.id_cliente=?",(rs,row)->mapReport(rs),author,clientId.toString());
            if(!existing.isEmpty()){
                if(ReportesVisibles.deleted(jdbc,existing.get(0).id()))throw new ResponseStatusException(HttpStatus.CONFLICT,"El reporte de esta solicitud fue eliminado por Administración. No se vuelve a enviar.");
                var r=existing.get(0);
                if(!r.descripcion().equals(description)||r.tipoIncidenteId()!=input.tipoIncidenteId()||r.latitud().compareTo(lat)!=0||r.longitud().compareTo(lng)!=0)
                    throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud ya existe con otros datos.");
                return validation(existing).get(0);
            }
        }
        territorio.require(lat.doubleValue(),lng.doubleValue());
        Boolean active = jdbc.query("SELECT activo FROM dbo.TiposIncidente WHERE id_tipo=?",
                (rs, row) -> rs.getBoolean("activo"), input.tipoIncidenteId()).stream().findFirst().orElse(false);
        if (!active) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo inexistente o inactivo.");
        Integer location = jdbc.queryForObject("INSERT INTO dbo.UbicacionesGPS (latitud, longitud) "
                + "OUTPUT INSERTED.id_ubicacion VALUES (?, ?)", Integer.class, lat, lng);
        Integer id = jdbc.queryForObject("INSERT INTO dbo.Reportes (id_ciudadano, id_tipo, id_ubicacion, descripcion,id_cliente) "
                + "OUTPUT INSERTED.id_reporte VALUES (?, ?, ?, ?,?)", Integer.class,
                author, input.tipoIncidenteId(), location, description,clientId==null?null:clientId.toString());
        if (id == null) throw new IllegalStateException("No se recibió el identificador del reporte.");
        return find(id, author);
    }

    private boolean coordinate(BigDecimal value, int limit) {
        return value != null && value.abs().compareTo(BigDecimal.valueOf(limit)) <= 0;
    }

    private Reporte mapReport(ResultSet rs) throws SQLException {
        return new Reporte(rs.getInt("id_reporte"), rs.getString("descripcion"),
                rs.getTimestamp("fecha_hora").toLocalDateTime().atOffset(ZoneOffset.UTC),
                rs.getString("estado"), rs.getInt("id_ciudadano"), rs.getInt("id_tipo"),
                rs.getString("tipo_nombre"), rs.getBigDecimal("latitud"), rs.getBigDecimal("longitud"),
                0,VerificacionService.CONFIRMACIONES_REQUERIDAS,List.of(),null,null);
    }

    public record Entrada(String descripcion, Integer tipoIncidenteId, Integer ciudadanoId,
                          BigDecimal latitud, BigDecimal longitud) { }
    public record Tipo(int id, String nombre, boolean activo) { }
    public record Reporte(int id, String descripcion, OffsetDateTime fechaRegistroUtc, String estado,
                          int ciudadanoId, int tipoIncidenteId, String tipoIncidenteNombre,
                          BigDecimal latitud, BigDecimal longitud, int confirmaciones, int confirmacionesRequeridas,
                          List<String> ciudadanosValidadores, String origenValidacion,
                          VerificacionAdministrador verificacionAdministrador) { }
    public record VerificacionAdministrador(String nombre, boolean confirma, OffsetDateTime fechaUtc) { }
}
