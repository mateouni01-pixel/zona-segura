using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.Session;
using ZonaSegura.Panel.Controllers;
using ZonaSegura.Panel.Models;
using ZonaSegura.Panel.Services;

internal static class CancelacionApiChecks
{
    public static async Task Run(IServiceProvider services,Action<bool,string> check)
    {
        var context=new DefaultHttpContext();
        context.Session=services.GetRequiredService<ISessionStore>().Create(
            Guid.NewGuid().ToString(),TimeSpan.FromMinutes(5),TimeSpan.FromSeconds(5),()=>true,true);
        context.Session.SetString("token","test-token");
        var accessor=new HttpContextAccessor();
        var previous=accessor.HttpContext;
        accessor.HttpContext=context;
        try{
            // A real HttpClient timeout must become an API timeout, without retrying a POST.
            using(var handler=new WaitingHandler())
            using(var http=new HttpClient(handler){BaseAddress=new Uri("https://api.test/"),Timeout=TimeSpan.FromMilliseconds(50)}){
                var api=new ZonaApi(http,accessor);
                ApiException? timeout=null;
                try{await api.Send<string>(HttpMethod.Post,"api/reportes",new{descripcion="Prueba de tiempo de espera"},true,CancellationToken.None);}
                catch(ApiException error){timeout=error;}
                check(timeout?.Status==504&&timeout.Message.Contains("tardó demasiado"),"El tiempo de espera real de HttpClient se comunica como error 504");
                check(handler.Requests==1,"Una operación que agotó su tiempo no se reenvía automáticamente");
            }

            // Cancel only after the handler receives the request, as happens when moving the map.
            using(var cancel=new CancellationTokenSource())
            using(var handler=new WaitingHandler())
            using(var http=new HttpClient(handler){BaseAddress=new Uri("https://api.test/")}){
                var operation=new ZonaApi(http,accessor).Get<string>("api/alcaldia/panel",cancel.Token);
                await handler.Entered.Task.WaitAsync(TimeSpan.FromSeconds(5));
                cancel.Cancel();
                try{await operation;}catch(OperationCanceledException){}
                check(operation.IsCanceled,"La cancelación del navegador conserva su estado y no se convierte en un fallo de la API");
            }

            foreach(var coverage in new[]{false,true}){
                using var cancel=new CancellationTokenSource();
                using var handler=new WaitingHandler();
                using var http=new HttpClient(handler){BaseAddress=new Uri("https://api.test/")};
                var controller=new PanelController(new ZonaApi(http,accessor)){
                    ControllerContext=new ControllerContext{HttpContext=context}
                };
                var operation=coverage?controller.Cobertura(cancel.Token):controller.Datos(new Filtros(),cancel.Token);
                await handler.Entered.Task.WaitAsync(TimeSpan.FromSeconds(5));
                cancel.Cancel();
                var result=await operation;
                check(result is StatusCodeResult{StatusCode:499},coverage
                    ?"Cancelar la cobertura se maneja sin dejar una excepción sin controlar"
                    :"Cancelar una consulta anterior del mapa se maneja sin dejar una excepción sin controlar");
            }

            using(var handler=new WaitingHandler())
            using(var http=new HttpClient(handler){BaseAddress=new Uri("https://api.test/"),Timeout=TimeSpan.FromMilliseconds(50)}){
                var controller=new PanelController(new ZonaApi(http,accessor)){
                    ControllerContext=new ControllerContext{HttpContext=context}
                };
                var result=await controller.Datos(new Filtros(),CancellationToken.None);
                check(result is ObjectResult{StatusCode:504},"El mapa devuelve un error 504 con mensaje cuando la API tarda demasiado");
            }
            check(context.Session.GetString("token")=="test-token","Cancelar o agotar una consulta no cierra la sesión ciudadana o institucional");
        }finally{accessor.HttpContext=previous;}
    }

    private sealed class WaitingHandler:HttpMessageHandler
    {
        public TaskCompletionSource Entered{get;}=new(TaskCreationOptions.RunContinuationsAsynchronously);
        public int Requests{get;private set;}
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request,CancellationToken ct)
        {
            Requests++;
            Entered.TrySetResult();
            await Task.Delay(Timeout.Infinite,ct);
            throw new InvalidOperationException("La petición de prueba debe finalizar por cancelación.");
        }
    }
}
