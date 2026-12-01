using System.Globalization;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using System.Text.Json;
using ZonaSegura.Panel.Models;
using ZonaSegura.Panel.Services;
namespace ZonaSegura.Panel.Controllers;
[Authorize(Roles="PERSONAL_ALCALDIA")]
public sealed class PanelController(ZonaApi api):PanoramaController(api,"api/alcaldia/panel")
{
    [HttpGet]public async Task<IActionResult> Index(Filtros filtros,CancellationToken ct)=>View(await CargarPanorama(filtros,ct));
    [HttpGet]public Task<IActionResult> Datos(Filtros filtros,CancellationToken ct)=>ConsultarDatos(filtros,ct);
    [HttpGet]public Task<IActionResult> Cobertura(CancellationToken ct)=>ConsultarCobertura(ct);
    [HttpGet]public async Task<IActionResult> Recursos(CancellationToken ct)=>await Listado<Recurso>("api/recursos",ct);
    [HttpGet]public async Task<IActionResult> Unidades(CancellationToken ct)
    {
        var model=new UnidadesOperativasModel();
        try{
            model.Unidades=await Api.Get<List<Unidad>>("api/unidades",ct);
            model.Usuarios=await Api.Get<List<UsuarioOperativo>>("api/unidades/usuarios-operativos",ct);
        }catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){
            model.Error=e is ApiException{Status:404}?"Actualiza y reinicia el backend para consultar los usuarios operativos.":e is ApiException?e.Message:"No se pudieron consultar las unidades y sus usuarios. Revisa la conexión y vuelve a intentar.";
        }
        return View(model);
    }
    [HttpGet]public async Task<IActionResult> Ordenes(CancellationToken ct)=>await Listado<Orden>("api/intervenciones/ordenes",ct);
    private async Task<IActionResult> Listado<T>(string path,CancellationToken ct){try{return View(await Api.Get<List<T>>(path,ct));}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]=e is ApiException?e.Message:"No se pudo cargar la información.";return RedirectToAction(nameof(Index));}}
    [HttpGet]public async Task<IActionResult> EditarRecurso(int? id,CancellationToken ct)
    {try{var model=new RecursoModel{Unidades=await Api.Get<List<Unidad>>("api/unidades",ct)};if(id.HasValue){var r=(await Api.Get<List<Recurso>>("api/recursos",ct)).SingleOrDefault(r=>r.Id==id);if(r==null)return NotFound();model.Id=r.Id;model.Nombre=r.Nombre;model.Tipo=r.Tipo;model.UnidadId=r.UnidadId;model.Disponible=r.Disponible;model.Activo=r.Activo;}return View(model);}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]="No se pudo cargar el recurso.";return RedirectToAction(nameof(Recursos));}}
    [HttpPost]public async Task<IActionResult> EditarRecurso(RecursoModel model,CancellationToken ct)
    {try{model.Unidades=await Api.Get<List<Unidad>>("api/unidades",ct);if(ModelState.IsValid){await Api.Send<string>(model.Id.HasValue?HttpMethod.Put:HttpMethod.Post,"api/recursos"+(model.Id.HasValue?"/"+model.Id:""),new{model.Nombre,model.Tipo,model.UnidadId,model.Disponible,model.Activo},true,ct);TempData["Exito"]="Recurso guardado.";return RedirectToAction(nameof(Recursos));}}
        catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){ModelState.AddModelError("",e is ApiException?e.Message:"No se pudo guardar el recurso.");}return View(model);}
    [HttpPost]public async Task<IActionResult> CrearUnidad(string nombre,CancellationToken ct)
    {if(string.IsNullOrWhiteSpace(nombre)||nombre.Trim().Length>150){TempData["Error"]="Indica un nombre de hasta 150 caracteres.";return RedirectToAction(nameof(Unidades));}try{await Api.Send<string>(HttpMethod.Post,"api/unidades",new{nombre},true,ct);TempData["Exito"]="Unidad registrada.";}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]=e is ApiException?e.Message:"No se pudo crear la unidad.";}return RedirectToAction(nameof(Unidades));}
    [HttpPost]public async Task<IActionResult> AsociarMiembro(int id,int usuarioId,CancellationToken ct)
    {if(id<=0||usuarioId<=0){TempData["Error"]="Indica unidad y usuario válidos.";return RedirectToAction(nameof(Unidades));}try{await Api.Send<string>(HttpMethod.Post,$"api/unidades/{id}/miembros",new{usuarioId},true,ct);TempData["Exito"]="Cuenta operativa asociada.";}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]=e is ApiException?e.Message:"No se pudo asociar la cuenta.";}return RedirectToAction(nameof(Unidades));}
    [HttpPost]public async Task<IActionResult> RetirarMiembro(int id,int usuarioId,CancellationToken ct)
    {if(id<=0||usuarioId<=0){TempData["Error"]="Indica unidad y usuario válidos.";return RedirectToAction(nameof(Unidades));}try{await Api.Send<string>(HttpMethod.Delete,$"api/unidades/{id}/miembros/{usuarioId}",null,true,ct);TempData["Exito"]="Usuario retirado de la unidad. Su cuenta se conserva.";}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]=e is ApiException?e.Message:"No se pudo retirar al usuario.";}return RedirectToAction(nameof(Unidades));}
    [HttpPost]public async Task<IActionResult> EliminarUnidad(int id,CancellationToken ct)
    {if(id<=0){TempData["Error"]="Indica una unidad válida.";return RedirectToAction(nameof(Unidades));}try{await Api.Send<string>(HttpMethod.Delete,$"api/unidades/{id}",null,true,ct);TempData["Exito"]="Unidad eliminada. Sus usuarios quedan libres para asociarlos y se conserva el historial.";}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]=e is ApiException?e.Message:"No se pudo eliminar la unidad.";}return RedirectToAction(nameof(Unidades));}
    [HttpGet]public async Task<IActionResult> Asignar(int id,CancellationToken ct)
    {try{var item=(await Api.Get<List<Caso>>("api/intervenciones",ct)).SingleOrDefault(c=>c.Id==id&&c.Estado=="VALIDADO");if(item==null)return NotFound();return View(new AsignarModel{ReporteId=id,Recursos=item.RecursosDisponibles});}catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){TempData["Error"]="No se pudo cargar la asignación.";return RedirectToAction(nameof(Index));}}
    [HttpPost]public async Task<IActionResult> Asignar(AsignarModel model,CancellationToken ct)
    {if(!Guid.TryParse(model.SolicitudId,out _))ModelState.AddModelError("","Solicitud inválida.");try{var item=(await Api.Get<List<Caso>>("api/intervenciones",ct)).SingleOrDefault(c=>c.Id==model.ReporteId);model.Recursos=item?.RecursosDisponibles??[];if(ModelState.IsValid){await Api.Send<string>(HttpMethod.Post,"api/intervenciones",new{model.ReporteId,model.RecursoId,model.TipoOrden,model.Instrucciones,model.SolicitudId},true,ct);TempData["Exito"]="Orden creada y recurso reservado.";return RedirectToAction(nameof(Ordenes));}}
        catch(Exception e)when(e is ApiException or HttpRequestException or TaskCanceledException){ModelState.AddModelError("",e is ApiException?e.Message:"No se pudo confirmar la orden. Conserva esta solicitud al reintentar.");}return View(model);}
    [AllowAnonymous]public IActionResult Error()=>View();
}
