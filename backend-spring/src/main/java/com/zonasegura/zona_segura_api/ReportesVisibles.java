package com.zonasegura.zona_segura_api;

import org.springframework.jdbc.core.JdbcTemplate;

/** La marca de eliminación es un evento administrativo permanente; conserva todas las relaciones. */
final class ReportesVisibles {
    static String condition(String alias){
        return "NOT EXISTS(SELECT 1 FROM dbo.AuditoriaAdministrativa eliminacion WHERE eliminacion.accion='REPORTE_ELIMINADO' AND eliminacion.objetivo_id="+alias+".id_reporte)";
    }
    static boolean deleted(JdbcTemplate db,int id){
        Integer count=db.queryForObject("SELECT COUNT(*) FROM dbo.AuditoriaAdministrativa WHERE accion='REPORTE_ELIMINADO' AND objetivo_id=?",Integer.class,id);
        return count!=null&&count>0;
    }
    private ReportesVisibles(){}
}
