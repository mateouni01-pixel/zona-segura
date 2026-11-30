using System.Globalization;
using System.Text.Json;
using Microsoft.AspNetCore.Mvc;
using ZonaSegura.Panel.Models;
using ZonaSegura.Panel.Services;

namespace ZonaSegura.Panel.Controllers;

public abstract class PanoramaController(ZonaApi api,string rutaPanel):SesionController
{
    protected ZonaApi Api{get;}=api;
    private void ValidarFiltros(Filtros filtros)
    {
        if(filtros.Desde>filtros.Hasta||filtros.Hasta.DayNumber-filtros.Desde.DayNumber>365)ModelState.AddModelError("","El rango debe estar ordenado y abarcar como máximo 366 días.");
        if(!string.IsNullOrWhiteSpace(filtros.Estado)&&!new[]{"PENDIENTE_VALIDACION","VALIDADO","RECHAZADO","EN_ATENCION","ATENDIDO"}.Contains(filtros.Estado))ModelState.AddModelError("","Estado inválido.");
        var bounds=new[]{filtros.Sur,filtros.Oeste,filtros.Norte,filtros.Este};
        int count=bounds.Count(value=>value.HasValue);
        if(count!=0&&(count!=4||bounds.Any(value=>!value.HasValue||!double.IsFinite(value.Value))||filtros.Sur>=filtros.Norte||filtros.Oeste>=filtros.Este))ModelState.AddModelError("","El área debe tener cuatro límites geográficos válidos y ordenados.");
    }

    private string Query(Filtros f)=>rutaPanel+"?desde="+f.Desde.ToString("yyyy-MM-dd")+"&hasta="+f.Hasta.ToString("yyyy-MM-dd")
        +(f.TipoIncidenteId.HasValue?"&tipoIncidenteId="+f.TipoIncidenteId:"")+(string.IsNullOrWhiteSpace(f.Estado)?"":"&estado="+Uri.EscapeDataString(f.Estado))
        +(f.VeracidadMinima.HasValue?"&veracidadMinima="+f.VeracidadMinima.Value.ToString(CultureInfo.InvariantCulture):"")
        +(f.Sur.HasValue?"&sur="+f.Sur.Value.ToString(CultureInfo.InvariantCulture)+"&oeste="+f.Oeste!.Value.ToString(CultureInfo.InvariantCulture)+"&norte="+f.Norte!.Value.ToString(CultureInfo.InvariantCulture)+"&este="+f.Este!.Value.ToString(CultureInfo.InvariantCulture):"");

    protected async Task<PanelModel> CargarPanorama(Filtros filtros,CancellationToken ct)
    {
        var model=new PanelModel{Filtros=filtros};
        ValidarFiltros(filtros);
        try{model.Tipos=await Api.Get<List<Tipo>>("api/tipos-incidente",ct);if(ModelState.IsValid)model.Datos=await Api.Get<Resumen>(Query(filtros),ct);}
        catch(ApiException e){model.Error=e.Message;}catch(HttpRequestException){model.Error="No se pudo conectar con la API.";}catch(TaskCanceledException){model.Error="La API tardó demasiado en responder.";}
        return model;
    }

    protected async Task<IActionResult> ConsultarDatos(Filtros filtros,CancellationToken ct)
    {
        ValidarFiltros(filtros);
        if(!ModelState.IsValid)return BadRequest(new{mensaje=string.Join(" ",ModelState.Values.SelectMany(value=>value.Errors).Select(error=>string.IsNullOrEmpty(error.ErrorMessage)?"Revisa los filtros de la consulta.":error.ErrorMessage).Distinct())});
        try{return Json(await Api.Get<Resumen>(Query(filtros),ct));}
        catch(ApiException e){return StatusCode(e.Status,new{mensaje=e.Message});}
        catch(HttpRequestException){return StatusCode(502,new{mensaje="No se pudo conectar con la API. El mapa y los indicadores no se actualizaron."});}
        catch(OperationCanceledException)when(ct.IsCancellationRequested){return StatusCode(StatusCodes.Status499ClientClosedRequest);}
    }

    protected async Task<IActionResult> ConsultarCobertura(CancellationToken ct)
    {
        try{return Json(await Api.Get<JsonElement>("api/territorio/cobertura",ct));}
        catch(ApiException e){return StatusCode(e.Status,new{mensaje=e.Message});}
        catch(HttpRequestException){return StatusCode(502,new{mensaje="No se pudieron cargar los límites de cobertura."});}
        catch(OperationCanceledException)when(ct.IsCancellationRequested){return StatusCode(StatusCodes.Status499ClientClosedRequest);}
    }
}
