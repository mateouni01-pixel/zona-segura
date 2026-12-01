using System.Net;
using System.Net.Http.Json;
using System.Security.Claims;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.RegularExpressions;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Options;
using ZonaSegura.Panel.Controllers;
using ZonaSegura.Panel.Models;
using ZonaSegura.Panel.Services;

// Servidor de prueba aislado: identidad y API simuladas, sin acceso a SQL Server.
var builder=WebApplication.CreateBuilder(args);
builder.WebHost.UseUrls("http://127.0.0.1:0");
builder.Logging.ClearProviders();
builder.Services.AddDataProtection().UseEphemeralDataProtectionProvider();
builder.Services.AddControllersWithViews(options=>options.Filters.Add(new AutoValidateAntiforgeryTokenAttribute()))
    .AddApplicationPart(typeof(AdminController).Assembly);
builder.Services.AddDistributedMemoryCache();
builder.Services.AddSession();
builder.Services.AddHttpContextAccessor();
builder.Services.AddAuthentication(options=>{
    options.DefaultScheme="Test";
    options.DefaultSignInScheme=CookieAuthenticationDefaults.AuthenticationScheme;
    options.DefaultSignOutScheme=CookieAuthenticationDefaults.AuthenticationScheme;
}).AddPolicyScheme("Test","Identidad de prueba o sesión real",options=>
    options.ForwardDefaultSelector=context=>context.Request.Headers.ContainsKey("X-Test-Role")?"Header":CookieAuthenticationDefaults.AuthenticationScheme)
    .AddScheme<AuthenticationSchemeOptions,TestIdentity>("Header",_=>{})
    .AddCookie(options=>{options.LoginPath="/Cuenta/Ingresar";options.AccessDeniedPath="/Cuenta/AccesoDenegado";});
builder.Services.AddAuthorization();builder.Services.AddInterfacesUsuario();
builder.Services.AddSingleton<GuiasUso>();
var api=new FakeApi();
builder.Services.AddTransient(provider=>new ZonaApi(new HttpClient(api,false){BaseAddress=new Uri("https://api.test/")},provider.GetRequiredService<IHttpContextAccessor>()));
await using var app=builder.Build();
app.UseRouting();app.UseSession();app.UseAuthentication();
app.Use(async(context,next)=>{if(context.Request.Headers.ContainsKey("X-Test-Role")&&context.User.Identity?.IsAuthenticated==true)context.Session.SetString("token","test-token");await next();});
app.UseAuthorization();
app.MapControllerRoute("default","{controller=Cuenta}/{action=Index}/{id?}");
await app.StartAsync();
try{
    using var client=new HttpClient(new HttpClientHandler{AllowAutoRedirect=false}){BaseAddress=new Uri(app.Urls.Single())};
    var checks=0;
    void Check(bool ok,string message){if(!ok)throw new InvalidOperationException(message);checks++;Console.WriteLine("PASS: "+message);}
    await CancelacionApiChecks.Run(app.Services,Check);
    using(var anonymous=await client.GetAsync("/Admin/CrearUsuario"))Check(anonymous.StatusCode==HttpStatusCode.Redirect&&anonymous.Headers.Location!.ToString().Contains("/Cuenta/Ingresar"),"El formulario exige iniciar sesión");
    client.DefaultRequestHeaders.Add("X-Test-Role","PERSONAL_ALCALDIA");
    using(var citizen=await client.GetAsync("/Admin/CrearUsuario"))Check(citizen.StatusCode==HttpStatusCode.Forbidden,"Personal municipal no puede abrir creación de cuentas");
    client.DefaultRequestHeaders.Remove("X-Test-Role");client.DefaultRequestHeaders.Add("X-Test-Role","ADMINISTRADOR");
    var html=await client.GetStringAsync("/Admin/CrearUsuario");
    Check(html.Contains("Crear usuario")&&html.Contains("value=\"ADMINISTRADOR\""),"Administrador puede abrir el formulario y seleccionar otros administradores");
    Check(html.Contains("portal-admin"),"La sesión administrativa muestra su propio panel");
    var token=WebUtility.HtmlDecode(Regex.Match(html,"name=\"__RequestVerificationToken\"[^>]*value=\"([^\"]+)\"").Groups[1].Value);
    Check(token.Length>0,"Formulario contiene protección antifalsificación");
    List<KeyValuePair<string,string>> Fields(bool includeRoles=true)=>[
        new("__RequestVerificationToken",token),new("Nombre","Cuenta de prueba"),new("Correo","prueba@example.com"),
        new("Password","ClaveSegura123"),new("ConfirmarPassword","ClaveSegura123"),new("Motivo","Alta autorizada para pruebas"),
        ..(includeRoles?new[]{new KeyValuePair<string,string>("Roles","ADMINISTRADOR")}:[])
    ];
    using(var forbiddenRequest=new HttpRequestMessage(HttpMethod.Post,"/Admin/CrearUsuario") {Content=new FormUrlEncodedContent(Fields())}){
        forbiddenRequest.Headers.Add("X-Test-Role","PERSONAL_ALCALDIA");
        using var forbidden=await client.SendAsync(forbiddenRequest);
        Check(forbidden.StatusCode==HttpStatusCode.Forbidden&&api.Requests==0,"Se bloquea también el envío directo de personal municipal");
    }
    using(var withoutCsrf=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(Fields().Where(pair=>pair.Key!="__RequestVerificationToken"))))
        Check(withoutCsrf.StatusCode==HttpStatusCode.BadRequest&&api.Requests==0,"Se bloquea la creación sin token antifalsificación");
    using(var withoutRole=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(Fields(false)))){
        var body=WebUtility.HtmlDecode(await withoutRole.Content.ReadAsStringAsync());
        Check(body.Contains("Selecciona al menos un rol")&&api.Requests==0,"Ningún rol seleccionado muestra error y no crea cuentas");
    }
    var mismatch=Fields();mismatch.RemoveAll(pair=>pair.Key=="ConfirmarPassword");mismatch.Add(new("ConfirmarPassword","OtraClave123"));
    using(var invalid=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(mismatch))){
        var body=WebUtility.HtmlDecode(await invalid.Content.ReadAsStringAsync());
        Check(body.Contains("Las contraseñas no coinciden")&&api.Requests==0,"Contraseñas distintas se rechazan antes de llamar a la API");
        Check(!body.Contains("value=\"ClaveSegura123\"")&&!body.Contains("value=\"OtraClave123\""),"Las contraseñas no se vuelven a incluir en el HTML");
    }
    var oversized=Fields();oversized.RemoveAll(pair=>pair.Key is "Password" or "ConfirmarPassword");
    var longPassword=string.Concat(Enumerable.Repeat("😀",19));oversized.Add(new("Password",longPassword));oversized.Add(new("ConfirmarPassword",longPassword));
    using(var invalid=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(oversized))){
        Check(WebUtility.HtmlDecode(await invalid.Content.ReadAsStringAsync()).Contains("72 bytes")&&api.Requests==0,"Se valida el límite de contraseña en bytes UTF-8");
    }
    api.Duplicate=true;
    using(var duplicate=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(Fields()))){
        var body=WebUtility.HtmlDecode(await duplicate.Content.ReadAsStringAsync());
        Check(body.Contains("El correo ya está registrado")&&!body.Contains("value=\"ClaveSegura123\""),"Correo duplicado muestra el error conservando las contraseñas vacías");
    }
    api.Duplicate=false;
    using(var created=await client.PostAsync("/Admin/CrearUsuario",new FormUrlEncodedContent(Fields()))){
        Check(created.StatusCode==HttpStatusCode.Redirect&&created.Headers.Location?.ToString()=="/Admin","Creación correcta redirige al directorio de usuarios");
        Check(api.LastBody.GetProperty("roles")[0].GetString()=="ADMINISTRADOR"&&!api.LastBody.TryGetProperty("confirmarPassword",out _),"Se envían los roles al endpoint administrativo sin confirmación de contraseña");
    }
    var directory=await client.GetStringAsync("/Admin");
    Check(directory.Contains("/Admin/CrearUsuario")&&WebUtility.HtmlDecode(directory).Contains("Ya puede iniciar sesión"),"Directorio ofrece crear usuarios y muestra confirmación");
    client.DefaultRequestHeaders.Remove("X-Test-Role");client.DefaultRequestHeaders.Add("X-Test-Role","PERSONAL_ALCALDIA");
    using(var forbidden=await client.GetAsync("/Admin/Verificar"))Check(forbidden.StatusCode==HttpStatusCode.Forbidden,"Alcaldía no puede abrir la revisión administrativa");
    using(var legacy=await client.GetAsync("/Panel/Verificar"))Check(legacy.StatusCode is HttpStatusCode.Forbidden or HttpStatusCode.NotFound,"La antigua pantalla municipal no permite validar reportes");
    client.DefaultRequestHeaders.Remove("X-Test-Role");client.DefaultRequestHeaders.Add("X-Test-Role","ADMINISTRADOR");
    var review=WebUtility.HtmlDecode(await client.GetStringAsync("/Admin/Verificar"));
    Check(review.Contains("Validar reportes")&&review.Contains("/Admin/Verificar")&&!review.Contains("/Panel/Verificar"),"La validación manual aparece solo en el menú administrativo");
    var callsBeforeDecision=api.Requests;
    var decision=new List<KeyValuePair<string,string>>{new("__RequestVerificationToken",token),new("Id","10"),new("Motivo","Revisión fundamentada de la evidencia")};
    using(var missing=await client.PostAsync("/Admin/Verificar",new FormUrlEncodedContent(decision)))
        Check(missing.StatusCode==HttpStatusCode.Redirect&&api.Requests==callsBeforeDecision,"No se registra un rechazo si falta una decisión explícita");
    decision.Add(new("Confirma","true"));
    using(var verified=await client.PostAsync("/Admin/Verificar",new FormUrlEncodedContent(decision)))
        Check(verified.StatusCode==HttpStatusCode.Redirect&&api.LastPath=="/api/admin/reportes/10/verificacion"&&api.LastBody.GetProperty("confirma").GetBoolean(),"Administrador valida mediante el endpoint administrativo");
    // Desde aquí se prueba el acceso real del controlador con cookies y sesión MVC.
    HttpClient NewClient()=>new(new HttpClientHandler{AllowAutoRedirect=false}){BaseAddress=client.BaseAddress};
    string Csrf(string body)=>WebUtility.HtmlDecode(Regex.Match(body,"name=\"__RequestVerificationToken\"[^>]*value=\"([^\"]+)\"").Groups[1].Value);
    async Task<HttpResponseMessage> Login(HttpClient browser,params string[] roles){
        api.LoginRoles=roles;
        var login=await browser.GetStringAsync("/Cuenta/Ingresar");
        return await browser.PostAsync("/Cuenta/Ingresar",new FormUrlEncodedContent(new Dictionary<string,string>{
            ["__RequestVerificationToken"]=Csrf(login),["Correo"]="prueba@example.com",["Password"]="ClaveSegura123"
        }));
    }
    async Task<HttpResponseMessage> Choose(HttpClient browser,string role){
        var selection=await browser.GetStringAsync("/Cuenta/Interfaces");
        return await browser.PostAsync("/Cuenta/ElegirInterfaz",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=Csrf(selection),["rol"]=role}));
    }
    using var publicBrowser=NewClient();
    using(var root=await publicBrowser.GetAsync("/"))Check(root.Headers.Location?.ToString()=="/Cuenta/Ingresar","La raíz anónima dirige al acceso");
    var access=WebUtility.HtmlDecode(await publicBrowser.GetStringAsync("/Cuenta/Ingresar"));
    Check(access.Contains("portal-acceso")&&access.Contains("roles de tu cuenta")&&!access.Contains("<select"),"El login explica la elección posterior sin conceder roles");
    var registry=app.Services.GetRequiredService<InterfacesUsuario>();
    string[] allRoles=["CIUDADANO","PERSONAL_ALCALDIA","ADMINISTRADOR","UNIDAD_OPERATIVA"];
    string[] destinations=["/Ciudadano","/Panel","/Admin/Inicio","/Operativa"];
    for(int mask=1;mask<16;mask++){
        var roles=allRoles.Where((role,index)=>(mask&(1<<index))!=0).ToArray();
        using var browser=NewClient();
        using(var login=await Login(browser,roles))Check(login.StatusCode==HttpStatusCode.Redirect&&login.Headers.Location?.ToString()=="/Cuenta/Interfaces",$"Combinación {mask}: login abre el selector");
        var selection=await browser.GetStringAsync("/Cuenta/Interfaces");
        Check(allRoles.All(role=>selection.Contains("data-rol=\""+role+"\"")==roles.Contains(role)),$"Combinación {mask}: solo aparecen los roles asignados");
        foreach(var role in roles){
            using var selected=await Choose(browser,role);
            Check(selected.StatusCode==HttpStatusCode.Redirect&&selected.Headers.Location?.ToString()==destinations[Array.IndexOf(allRoles,role)],$"Combinación {mask}: abre {role}");
            using var root=await browser.GetAsync("/");
            Check(root.Headers.Location?.ToString()==destinations[Array.IndexOf(allRoles,role)],$"Combinación {mask}: conserva la interfaz elegida");
        }
    }
    using var adminBrowser=NewClient();
    using(var login=await Login(adminBrowser,"ADMINISTRADOR"))Check(login.Headers.Location?.ToString()=="/Cuenta/Interfaces","Administrador elige su interfaz");
    using(var chosen=await Choose(adminBrowser,"ADMINISTRADOR"))Check(chosen.Headers.Location?.ToString()=="/Admin/Inicio","La estrategia administrativa abre su inicio");
    var adminHome=WebUtility.HtmlDecode(await adminBrowser.GetStringAsync("/Admin/Inicio"));
    Check(adminHome.Contains("portal-admin")&&adminHome.Contains("Administra Zona Segura")&&!adminHome.Contains("Menú de Personal de Alcaldía"),"El menú administrativo no mezcla otros roles");
    Check(adminHome.Contains("risk-map")&&adminHome.Contains("panel-indicadores")&&Regex.Matches(adminHome,"data-metric=").Count==7,"Administración ve el mapa y los siete indicadores en su inicio");
    Check(adminHome.Contains("panel-filtros")&&adminHome.Contains("panel-reportes")&&adminHome.Contains("critical-zones"),"Administración dispone de filtros, reportes del área y zonas críticas");
    Check(adminHome.Contains("data-datos-url=\"/Admin/Datos\"")&&adminHome.Contains("data-cobertura-url=\"/Admin/Cobertura\"")&&adminHome.Contains("href=\"/Admin/Inicio\">Limpiar"),"Los filtros y las consultas del mapa conservan la interfaz administrativa");
    Check(adminHome.Contains("Revisar reportes")&&!adminHome.Contains("Crear orden")&&!adminHome.Contains("/Panel/Asignar"),"El panorama administrativo enlaza la revisión de reportes y conserva las acciones propias del rol");
    Check(adminHome.Contains("/Admin/CrearUsuario")&&adminHome.Contains("/Admin/Auditoria")&&adminHome.Contains("/Admin/Moderacion"),"El mapa conserva los accesos a usuarios, moderación y auditoría");
    using(var data=await adminBrowser.GetAsync("/Admin/Datos?Desde=2026-11-20&Hasta=2026-11-25&TipoIncidenteId=3&Estado=VALIDADO&VeracidadMinima=0.5&Sur=-17.80&Oeste=-63.20&Norte=-17.70&Este=-63.10")){
        var content=await data.Content.ReadFromJsonAsync<JsonElement>();
        Check(data.StatusCode==HttpStatusCode.OK&&api.LastPath=="/api/admin/panel"&&content.GetProperty("reportes").GetArrayLength()==2,"Un administrador sin rol municipal consulta los datos por el endpoint administrativo");
        Check(api.LastQuery?.Contains("tipoIncidenteId=3")==true&&api.LastQuery.Contains("estado=VALIDADO")&&api.LastQuery.Contains("veracidadMinima=0.5")&&api.LastQuery.Contains("sur=-17.8"),"Los filtros y el área visible se transmiten a la API desde Administración");
    }
    using(var coverage=await adminBrowser.GetAsync("/Admin/Cobertura")){
        var content=await coverage.Content.ReadFromJsonAsync<JsonElement>();
        Check(coverage.StatusCode==HttpStatusCode.OK&&content.GetProperty("type").GetString()=="FeatureCollection","El mapa administrativo consulta la cobertura territorial");
    }
    var beforeInvalidBounds=api.Requests;
    using(var invalidBounds=await adminBrowser.GetAsync("/Admin/Datos?Sur=-17.8"))
        Check(invalidBounds.StatusCode==HttpStatusCode.BadRequest&&api.Requests==beforeInvalidBounds,"Administración rechaza límites incompletos antes de consultar la API");
    api.PanelUnavailable=true;
    var unavailableHome=WebUtility.HtmlDecode(await adminBrowser.GetStringAsync("/Admin/Inicio"));
    Check(unavailableHome.Contains("No se pudo consultar el panorama")&&!unavailableHome.Contains("id=\"panel-indicadores\"")&&unavailableHome.Contains("/Admin/CrearUsuario"),"Un fallo de la API se muestra sin inventar indicadores y mantiene las tareas administrativas");
    api.PanelUnavailable=false;
    using(var forbidden=await adminBrowser.GetAsync("/Panel"))Check(forbidden.StatusCode==HttpStatusCode.Redirect&&forbidden.Headers.Location!.ToString().Contains("/Cuenta/AccesoDenegado"),"Administrador sin rol municipal no entra al mapa por URL directa");
    using(var denied=await adminBrowser.GetAsync("/Cuenta/AccesoDenegado"))Check(denied.StatusCode==HttpStatusCode.Forbidden,"La falta de permisos responde 403");
    using var municipalBrowser=NewClient();
    using(var login=await Login(municipalBrowser,"PERSONAL_ALCALDIA")){}
    using(var chosen=await Choose(municipalBrowser,"PERSONAL_ALCALDIA")){}
    var municipalHome=WebUtility.HtmlDecode(await municipalBrowser.GetStringAsync("/Panel"));
    Check(municipalHome.Contains("portal-alcaldia")&&municipalHome.Contains("Mapa y reportes")&&!municipalHome.Contains("Menú de Administrador"),"Alcaldía conserva su propia interfaz");
    Check(!municipalHome.Contains("/Panel/Verificar")&&!municipalHome.Contains("data-verificar-url")&&municipalHome.Contains("En espera de validación"),"El mapa municipal conserva la separación de validación");
    Check(municipalHome.Contains("data-datos-url=\"/Panel/Datos\"")&&Regex.IsMatch(municipalHome,"/Panel/Asignar(?:/11|\\?id=11)")&&municipalHome.Contains("Crear orden"),"Alcaldía conserva su mapa y la creación de órdenes al compartir la vista");
    var moderationRaw=await adminBrowser.GetStringAsync("/Admin/Moderacion");
    var moderation=WebUtility.HtmlDecode(moderationRaw);
    Check(moderation.Contains("Eliminar reporte #10")&&moderation.Contains("Eliminar reporte #12")&&moderation.Contains("primero finaliza su orden activa"),"Administración puede eliminar reportes pendientes y cerrados, con aviso para los que están en atención");
    var reportToken=WebUtility.HtmlDecode(Regex.Match(moderationRaw,"name=\"__RequestVerificationToken\"[^>]*value=\"([^\"]+)\"").Groups[1].Value);
    var deletionFields=new Dictionary<string,string>{["__RequestVerificationToken"]=reportToken,["Id"]="10",["Motivo"]="Reporte duplicado revisado",["ConfirmacionId"]="11"};
    var beforeReportDeletion=api.ReportDeletions;
    using(var wrongConfirmation=await adminBrowser.PostAsync("/Admin/EliminarReporte",new FormUrlEncodedContent(deletionFields)))
        Check(wrongConfirmation.StatusCode==HttpStatusCode.Redirect&&api.ReportDeletions==beforeReportDeletion,"Un ID de confirmación distinto impide eliminar el reporte");
    deletionFields["ConfirmacionId"]="10";deletionFields["Motivo"]="corto";
    using(var shortReason=await adminBrowser.PostAsync("/Admin/EliminarReporte",new FormUrlEncodedContent(deletionFields)))
        Check(shortReason.StatusCode==HttpStatusCode.Redirect&&api.ReportDeletions==beforeReportDeletion,"La eliminación exige un motivo válido");
    deletionFields["Motivo"]="Reporte duplicado revisado";
    using(var deletedReport=await adminBrowser.PostAsync("/Admin/EliminarReporte",new FormUrlEncodedContent(deletionFields)))
        Check(deletedReport.StatusCode==HttpStatusCode.Redirect&&api.LastMethod==HttpMethod.Delete&&api.LastPath=="/api/admin/reportes/10"&&api.LastBody.GetProperty("confirmacionId").GetInt32()==10&&api.LastBody.GetProperty("motivo").GetString()=="Reporte duplicado revisado","La eliminación envía el ID, motivo y confirmación al endpoint exclusivo de Administración");
    beforeReportDeletion=api.ReportDeletions;
    using(var unsafeReport=await adminBrowser.PostAsync("/Admin/EliminarReporte",new FormUrlEncodedContent(new Dictionary<string,string>{["Id"]="10",["Motivo"]="Reporte duplicado revisado",["ConfirmacionId"]="10"})))
        Check(unsafeReport.StatusCode==HttpStatusCode.BadRequest&&api.ReportDeletions==beforeReportDeletion,"La eliminación de reportes está protegida contra solicitudes sin antifalsificación");
    using(var forbiddenReport=await municipalBrowser.PostAsync("/Admin/EliminarReporte",new FormUrlEncodedContent(deletionFields)))
        Check(forbiddenReport.StatusCode==HttpStatusCode.Redirect&&forbiddenReport.Headers.Location!.ToString().Contains("AccesoDenegado")&&api.ReportDeletions==beforeReportDeletion,"Personal de Alcaldía no puede eliminar reportes");
    var unitsRaw=await municipalBrowser.GetStringAsync("/Panel/Unidades");
    var units=WebUtility.HtmlDecode(unitsRaw);
    Check(units.Contains("#41")&&units.Contains("Ana <operativa>")&&units.Contains("#42")&&units.Contains("Luis Operativo"),"Alcaldía ve el ID y nombre de los usuarios operativos en Unidades");
    Check(units.Contains("Disponible para asociar")&&units.Contains("Sector 1")&&units.Contains("Unidad #1"),"Las cuentas sin unidad se distinguen de las ya asociadas");
    var associationForm=Regex.Match(units,"<form[^>]*action=\"/Panel/AsociarMiembro\"[\\s\\S]*?</form>").Value;
    Check(Regex.IsMatch(associationForm,"<select[^>]*name=\"usuarioId\"")&&associationForm.Contains("value=\"41\"")&&!Regex.IsMatch(associationForm,"<input[^>]*name=\"usuarioId\""),"La asociación permite elegir por ID y nombre en vez de escribir un identificador");
    Check(units.Contains("Retirar usuario")&&units.Contains("Eliminar unidad")&&units.Contains("Marta Inactiva"),"Las unidades muestran sus miembros, incluso inactivos, y las acciones de retiro y eliminación");
    Check(units.Contains("onsubmit=\"return confirm(")&&units.Contains("Se conserva el historial"),"Las acciones requieren confirmar e informan que se conserva el historial");
    Check(unitsRaw.Contains("Ana &lt;operativa&gt;")&&!unitsRaw.Contains("Ana <operativa>"),"Los nombres operativos se codifican como texto seguro en la página");
    api.NoOperationalUsers=true;
    var emptyUnits=WebUtility.HtmlDecode(await municipalBrowser.GetStringAsync("/Panel/Unidades"));
    Check(emptyUnits.Contains("No hay cuentas operativas activas disponibles")&&Regex.IsMatch(emptyUnits,"<select[^>]*disabled"),"Una lista vacía se explica y deshabilita la asociación");
    api.NoOperationalUsers=false;
    var unitToken=WebUtility.HtmlDecode(Regex.Match(unitsRaw,"name=\"__RequestVerificationToken\"[^>]*value=\"([^\"]+)\"").Groups[1].Value);
    using(var associated=await municipalBrowser.PostAsync("/Panel/AsociarMiembro",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=unitToken,["id"]="1",["usuarioId"]="41"})))
        Check(associated.StatusCode==HttpStatusCode.Redirect&&api.LastPath=="/api/unidades/1/miembros"&&api.LastBody.GetProperty("usuarioId").GetInt32()==41,"La selección envía el ID correcto al asociar la cuenta operativa");
    using(var removed=await municipalBrowser.PostAsync("/Panel/RetirarMiembro",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=unitToken,["id"]="1",["usuarioId"]="43"})))
        Check(removed.StatusCode==HttpStatusCode.Redirect&&api.LastMethod==HttpMethod.Delete&&api.LastPath=="/api/unidades/1/miembros/43","Retirar un usuario elimina únicamente su asociación con la unidad indicada");
    using(var deleted=await municipalBrowser.PostAsync("/Panel/EliminarUnidad",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=unitToken,["id"]="2"})))
        Check(deleted.StatusCode==HttpStatusCode.Redirect&&api.LastMethod==HttpMethod.Delete&&api.LastPath=="/api/unidades/2","Eliminar una unidad usa DELETE con el ID seleccionado");
    var beforeUnsafeDelete=api.UnitChanges;
    using(var missingToken=await municipalBrowser.PostAsync("/Panel/EliminarUnidad",new FormUrlEncodedContent(new Dictionary<string,string>{["id"]="1"})))
        Check(missingToken.StatusCode==HttpStatusCode.BadRequest&&api.UnitChanges==beforeUnsafeDelete,"No se elimina una unidad sin protección antifalsificación");
    using(var invalidId=await municipalBrowser.PostAsync("/Panel/RetirarMiembro",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=unitToken,["id"]="1",["usuarioId"]="0"})))
        Check(invalidId.StatusCode==HttpStatusCode.Redirect&&api.UnitChanges==beforeUnsafeDelete,"Los IDs inválidos no llegan a la API al retirar un usuario");
    api.UnitBusy=true;
    using(var blocked=await municipalBrowser.PostAsync("/Panel/EliminarUnidad",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=unitToken,["id"]="1"}))){}
    var blockedUnits=WebUtility.HtmlDecode(await municipalBrowser.GetStringAsync("/Panel/Unidades"));
    Check(blockedUnits.Contains("La unidad tiene órdenes activas"),"La página explica el bloqueo de eliminación por órdenes activas");
    api.UnitBusy=false;
    using(var forbiddenRemoval=await adminBrowser.PostAsync("/Panel/RetirarMiembro",new FormUrlEncodedContent(new Dictionary<string,string>{["id"]="1",["usuarioId"]="42"})))
        Check(forbiddenRemoval.StatusCode==HttpStatusCode.Redirect&&forbiddenRemoval.Headers.Location!.ToString().Contains("AccesoDenegado"),"El retiro de usuarios mantiene el permiso de Personal de Alcaldía");
    using(var deniedUnits=await adminBrowser.GetAsync("/Panel/Unidades"))
        Check(deniedUnits.StatusCode==HttpStatusCode.Redirect&&deniedUnits.Headers.Location!.ToString().Contains("AccesoDenegado"),"El listado de operativos conserva el permiso de Personal de Alcaldía");
    using(var deniedData=await municipalBrowser.GetAsync("/Admin/Datos"))
        Check(deniedData.StatusCode==HttpStatusCode.Redirect&&deniedData.Headers.Location!.ToString().Contains("AccesoDenegado"),"La nueva consulta administrativa sigue exigiendo el rol Administrador");
    using var combinedBrowser=NewClient();
    using(var login=await Login(combinedBrowser,"CIUDADANO","PERSONAL_ALCALDIA")){}
    using(var chosen=await Choose(combinedBrowser,"CIUDADANO")){}
    var citizenHome=WebUtility.HtmlDecode(await combinedBrowser.GetStringAsync("/Ciudadano"));
    Check(citizenHome.Contains("portal-ciudadano")&&citizenHome.Contains("Mis reportes")&&citizenHome.Contains("Cambiar interfaz")&&!citizenHome.Contains("Menú de Personal de Alcaldía"),"Ciudadano y Alcaldía: el usuario puede trabajar como ciudadano");
    using(var chosen=await Choose(combinedBrowser,"PERSONAL_ALCALDIA")){}
    Check(WebUtility.HtmlDecode(await combinedBrowser.GetStringAsync("/Panel/Recursos")).Contains("portal-alcaldia"),"Ciudadano y Alcaldía: cambiar adapta también las pantallas interiores");
    using(var spoofed=await Choose(combinedBrowser,"ADMINISTRADOR"))Check(spoofed.StatusCode==HttpStatusCode.Redirect&&spoofed.Headers.Location!.ToString().Contains("/Cuenta/AccesoDenegado"),"Elegir un rol no asignado no concede permisos");
    using var revokedRole=NewClient();
    using(var login=await Login(revokedRole,"CIUDADANO","ADMINISTRADOR")){}
    var beforeRevoke=await revokedRole.GetStringAsync("/Cuenta/Interfaces");
    api.LoginRoles=["CIUDADANO"];
    using(var revokedChoice=await revokedRole.PostAsync("/Cuenta/ElegirInterfaz",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=Csrf(beforeRevoke),["rol"]="ADMINISTRADOR"})))
        Check(revokedChoice.StatusCode==HttpStatusCode.Redirect&&revokedChoice.Headers.Location!.ToString().Contains("/Cuenta/AccesoDenegado"),"Se comprueban los roles actuales al elegir, incluso si se revocaron con el selector abierto");
    using(var csrf=await revokedRole.PostAsync("/Cuenta/ElegirInterfaz",new FormUrlEncodedContent(new Dictionary<string,string>{["rol"]="CIUDADANO"})))Check(csrf.StatusCode==HttpStatusCode.BadRequest,"Cambiar interfaz exige antifalsificación");
    using(var noRole=await Login(NewClient(),"ROL_DESCONOCIDO"))Check(noRole.StatusCode==HttpStatusCode.OK,"Un rol desconocido no inicia una sesión con interfaz");
    using var citizenBrowser=NewClient();
    using(var login=await Login(citizenBrowser,"CIUDADANO")){}
    using(var chosen=await Choose(citizenBrowser,"CIUDADANO")){}
    var historyRaw=await citizenBrowser.GetStringAsync("/Ciudadano");
    var history=WebUtility.HtmlDecode(historyRaw);
    Check(history.Contains("2 ciudadanos confirmaron")&&history.Contains("Ana <vecina>")&&history.Contains("Luis"),"Ciudadano ve cantidad y nombres de quienes confirmaron");
    Check(historyRaw.Contains("Ana &lt;vecina&gt;")&&!historyRaw.Contains("Ana <vecina>"),"Los nombres ciudadanos se codifican como texto seguro");
    Check(history.Contains("Validado por administrador")&&history.Contains("Administrador revisor")&&history.Contains("Rechazado por administrador"),"Ciudadano distingue confirmación y rechazo administrativos con responsable");
    Check(history.Contains("Aún no hay confirmaciones ciudadanas")&&history.Contains("Sin revisión administrativa registrada"),"Un reporte nuevo presenta cero confirmaciones sin inventar una revisión");
    var createReport=await citizenBrowser.GetStringAsync("/Ciudadano/CrearReporte");
    var createReportText=WebUtility.HtmlDecode(createReport);
    foreach(var category in new[]{"Alumbrado","Infraestructura peligrosa","Asalto","Confrontamiento","Manifestación","Accidente de tránsito","Otros"})
        Check(createReportText.Contains($">{category}</option>"),$"Crear reporte ofrece la categoría {category}");
    Check(!createReportText.Contains(">Tipo inactivo</option>"),"El formulario conserva únicamente las categorías activas");
    Check(Regex.IsMatch(createReport,"id=\"otro-tipo-incidente\"[^>]*hidden")&&Regex.IsMatch(createReport,"<input(?=[^>]*name=\"OtroTipoIncidente\")[^>]*disabled"),"El campo de Otros comienza oculto y deshabilitado");
    Check(createReport.Contains("obtener-ubicacion")&&createReport.Contains("SolicitudId"),"Ciudadano tiene creación de reportes con ubicación y solicitud única");
    var reportRequest=Guid.NewGuid().ToString();
    using(var created=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(new Dictionary<string,string>{
        ["__RequestVerificationToken"]=Csrf(createReport),["Descripcion"]="Incidente de prueba del ciudadano",["TipoIncidenteId"]="1",
        ["Latitud"]="-17.7833",["Longitud"]="-63.1821",["SolicitudId"]=reportRequest,["CiudadanoId"]="999"
    }))){
        if(created.StatusCode!=HttpStatusCode.Redirect){var body=await created.Content.ReadAsStringAsync();Console.WriteLine("Validación de reporte: "+string.Join("; ",Regex.Matches(body,"<li>(.*?)</li>").Select(match=>WebUtility.HtmlDecode(match.Groups[1].Value))));}
        Check(created.StatusCode==HttpStatusCode.Redirect&&created.Headers.Location?.ToString()=="/Ciudadano"&&api.LastIdempotencyKey==reportRequest&&!api.LastBody.TryGetProperty("ciudadanoId",out _),$"El reporte usa idempotencia y deja que la API determine al autor de la sesión (HTTP {(int)created.StatusCode}, ruta {created.Headers.Location}, API {api.LastPath})");
    }
    Check((await citizenBrowser.GetStringAsync("/Ciudadano/Mapa")).Contains("mapa-ciudadano"),"El mapa ciudadano consulta el resumen propio de la API");
    Dictionary<string,string> ReportFields(string type,string other,string description="Incidente de prueba del ciudadano")=>new(){
        ["__RequestVerificationToken"]=Csrf(createReport),["Descripcion"]=description,["TipoIncidenteId"]=type,
        ["OtroTipoIncidente"]=other,["Latitud"]="-17.783300",["Longitud"]="-63.182100",["SolicitudId"]=Guid.NewGuid().ToString()
    };
    var reportPosts=api.ReportRequests;
    using(var missingOther=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7","   ")))){
        var body=WebUtility.HtmlDecode(await missingOther.Content.ReadAsStringAsync());
        Check(missingOther.StatusCode==HttpStatusCode.OK&&body.Contains("Especifica el tipo de incidente.")&&api.ReportRequests==reportPosts,"Otros sin especificar se rechaza también al enviar sin JavaScript");
        Check(!Regex.IsMatch(body,"id=\"otro-tipo-incidente\"[^>]*hidden")&&!Regex.IsMatch(body,"<input(?=[^>]*name=\"OtroTipoIncidente\")[^>]*disabled"),"El error mantiene el campo de Otros visible para corregirlo");
    }
    using(var longOther=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7",new string('x',101)))))
        Check(longOther.StatusCode==HttpStatusCode.OK&&api.ReportRequests==reportPosts,"Otros rechaza nombres de más de 100 caracteres");
    using(var longDescription=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7","Ruido",new string('x',2000)))))
        Check(longDescription.StatusCode==HttpStatusCode.OK&&api.ReportRequests==reportPosts,"Se respeta el límite de la API al combinar Otros con la descripción");
    using(var inactiveType=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("8",""))))
        Check(inactiveType.StatusCode==HttpStatusCode.OK&&api.ReportRequests==reportPosts,"No se puede enviar una categoría inactiva manipulando el formulario");
    using(var shortDescription=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7","Ruido","          "))))
        Check(shortDescription.StatusCode==HttpStatusCode.OK&&api.ReportRequests==reportPosts,"El nombre de Otros no reemplaza la descripción obligatoria");
    using(var customReport=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7","  Ruido <nocturno>  "))))
        Check(customReport.StatusCode==HttpStatusCode.Redirect&&api.LastBody.GetProperty("descripcion").GetString()=="Otros: Ruido <nocturno>\n\nIncidente de prueba del ciudadano"&&api.LastBody.GetProperty("tipoIncidenteId").GetInt32()==7,"Otros guarda el tipo escrito y la descripción en el reporte enviado a la API");
    using(var boundary=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields("7","Ruido",new string('x',1986)))))
        Check(boundary.StatusCode==HttpStatusCode.Redirect&&api.LastBody.GetProperty("descripcion").GetString()!.Length==2000,"Otros admite exactamente 2000 caracteres en el texto guardado");
    foreach(var type in new[]{"1","3","4","5","6"}){
        using var regular=await citizenBrowser.PostAsync("/Ciudadano/CrearReporte",new FormUrlEncodedContent(ReportFields(type,"Texto anterior de Otros")));
        Check(regular.StatusCode==HttpStatusCode.Redirect&&api.LastBody.GetProperty("descripcion").GetString()=="Incidente de prueba del ciudadano"&&api.LastBody.GetProperty("tipoIncidenteId").GetInt32()==int.Parse(type),$"La categoría {type} se registra sin incorporar texto residual de Otros");
    }
    using(var denied=await citizenBrowser.GetAsync("/Operativa"))Check(denied.StatusCode==HttpStatusCode.Redirect&&denied.Headers.Location!.ToString().Contains("AccesoDenegado"),"Ciudadano no puede abrir la bandeja operativa sin ese rol");
    using var operationalBrowser=NewClient();
    using(var login=await Login(operationalBrowser,"UNIDAD_OPERATIVA")){}
    using(var chosen=await Choose(operationalBrowser,"UNIDAD_OPERATIVA")){}
    var inbox=WebUtility.HtmlDecode(await operationalBrowser.GetStringAsync("/Operativa"));
    Check(inbox.Contains("portal-operativa")&&inbox.Contains("Orden #31")&&inbox.Contains("Registrar atención"),"Unidad operativa tiene su bandeja de órdenes asignadas");
    Check(inbox.Contains("Patrulla / Unidad Operativa")&&inbox.Contains("mapa-patrulla")&&inbox.Contains("datos-mapa-patrulla")&&inbox.Contains("Avisos sin leer"),"Patrulla dispone de resumen, avisos y mapa de sus órdenes");
    var attended=WebUtility.HtmlDecode(await operationalBrowser.GetStringAsync("/Operativa?estado=ATENDIDA"));
    Check(attended.Contains("Orden #32")&&attended.Contains("Ronda finalizada")&&!attended.Contains("Orden #31")&&!attended.Contains("Registrar atención</a>"),"La vista Atendidas muestra resultados y excluye órdenes activas");
    Check(!inbox.Contains("Orden #32"),"La vista En atención excluye las intervenciones cerradas");
    using(var invalidFilter=await operationalBrowser.GetAsync("/Operativa?estado=DESCONOCIDO"))Check(invalidFilter.StatusCode==HttpStatusCode.BadRequest,"El filtro de la patrulla rechaza estados desconocidos");
    var attendance=await operationalBrowser.GetStringAsync("/Operativa/Atender/31");
    using(var closed=await operationalBrowser.PostAsync("/Operativa/Atender",new FormUrlEncodedContent(new Dictionary<string,string>{
        ["__RequestVerificationToken"]=Csrf(attendance),["Id"]="31",["Resultado"]="Atención completada de forma satisfactoria"
    })))Check(closed.StatusCode==HttpStatusCode.Redirect&&api.LastPath=="/api/operativa/ordenes/31/atender","Registrar atención usa el endpoint limitado a la unidad de la sesión");
    using(var foreign=await operationalBrowser.GetAsync("/Operativa/Atender/999"))Check(foreign.StatusCode==HttpStatusCode.NotFound,"No se puede abrir una orden ausente de la bandeja de la unidad");
    api.RejectProfile=true;
    using var revoked=NewClient();
    using(var login=await Login(revoked,"ADMINISTRADOR"))Check(login.StatusCode==HttpStatusCode.OK,"El login verifica el perfil vigente antes de iniciar la sesión");
    using(var home=await revoked.GetAsync("/Admin/Inicio"))Check(home.StatusCode==HttpStatusCode.Redirect&&home.Headers.Location!.ToString().Contains("/Cuenta/Ingresar"),"Un perfil rechazado por la API no deja una sesión autorizada");
    api.RejectProfile=false;
    api.ExpireSession=true;
    using(var expired=await combinedBrowser.GetAsync("/Panel/Recursos"))Check(expired.Headers.Location?.ToString()=="/Cuenta/Ingresar","Una API que devuelve 401 cierra la sesión y solicita ingresar nuevamente");
    api.ExpireSession=false;
    using(var home=await combinedBrowser.GetAsync("/Admin/Inicio"))Check(home.StatusCode==HttpStatusCode.Redirect&&home.Headers.Location!.ToString().Contains("/Cuenta/Ingresar"),"La sesión vencida tampoco permite volver al otro panel");
    var logoutToken=Csrf(adminHome);
    using(var logout=await adminBrowser.PostAsync("/Cuenta/Salir",new FormUrlEncodedContent(new Dictionary<string,string>{["__RequestVerificationToken"]=logoutToken})))Check(logout.StatusCode==HttpStatusCode.Redirect,"Cerrar sesión termina el acceso institucional");
    using(var home=await adminBrowser.GetAsync("/Admin/Inicio"))Check(home.StatusCode==HttpStatusCode.Redirect&&home.Headers.Location!.ToString().Contains("/Cuenta/Ingresar"),"Después de salir no se puede recuperar el panel por URL directa");
    using(var anonymous=await publicBrowser.GetAsync("/Admin/EliminarUsuario/42"))Check(anonymous.StatusCode==HttpStatusCode.Redirect,"Eliminar exige iniciar sesión");
    using var municipalDelete=new HttpRequestMessage(HttpMethod.Get,"/Admin/EliminarUsuario/42");
    municipalDelete.Headers.Add("X-Test-Role","PERSONAL_ALCALDIA");
    using(var forbidden=await client.SendAsync(municipalDelete))Check(forbidden.StatusCode==HttpStatusCode.Forbidden,"Alcaldía no puede abrir la eliminación de cuentas");
    var deletion=WebUtility.HtmlDecode(await client.GetStringAsync("/Admin/EliminarUsuario/42"));
    Check(deletion.Contains("Eliminar cuenta #42")&&deletion.Contains("ConfirmacionId")&&deletion.Contains("Esta acción es definitiva")&&api.DeleteRequests==0,"Abrir la confirmación muestra la cuenta y no elimina nada");
    var deletionToken=Csrf(deletion);
    List<KeyValuePair<string,string>> DeleteFields(string confirmation="42")=>[
        new("__RequestVerificationToken",deletionToken),new("Id","42"),new("Motivo","Cuenta duplicada de prueba"),new("ConfirmacionId",confirmation)
    ];
    using(var invalid=await client.PostAsync("/Admin/EliminarUsuario",new FormUrlEncodedContent(DeleteFields("43"))))
        Check(WebUtility.HtmlDecode(await invalid.Content.ReadAsStringAsync()).Contains("no coincide")&&api.DeleteRequests==0,"La confirmación debe coincidir con el ID de la cuenta");
    using(var invalid=await client.PostAsync("/Admin/EliminarUsuario",new FormUrlEncodedContent(DeleteFields().Where(pair=>pair.Key!="__RequestVerificationToken"))))
        Check(invalid.StatusCode==HttpStatusCode.BadRequest&&api.DeleteRequests==0,"Eliminar exige protección antifalsificación");
    using(var own=await client.GetAsync("/Admin/EliminarUsuario/1"))Check(own.StatusCode==HttpStatusCode.Redirect&&api.DeleteRequests==0,"La cuenta administrativa propia no se puede eliminar");
    api.LinkedDeletion=true;
    using(var linked=await client.PostAsync("/Admin/EliminarUsuario",new FormUrlEncodedContent(DeleteFields())))
        Check(linked.StatusCode==HttpStatusCode.OK&&WebUtility.HtmlDecode(await linked.Content.ReadAsStringAsync()).Contains("actividad vinculada"),"La web muestra la restricción de historial que devuelve la API");
    api.LinkedDeletion=false;
    using(var removed=await client.PostAsync("/Admin/EliminarUsuario",new FormUrlEncodedContent(DeleteFields())))
        Check(removed.StatusCode==HttpStatusCode.Redirect&&removed.Headers.Location?.ToString()=="/Admin"&&api.LastPath=="/api/admin/usuarios/42"&&api.LastBody.GetProperty("confirmacionId").GetInt32()==42,"Eliminar usa DELETE con motivo y confirmación y vuelve al directorio");
    Check(WebUtility.HtmlDecode(await client.GetStringAsync("/Admin")).Contains("se eliminó definitivamente"),"El directorio confirma la eliminación definitiva");
    using(var noSession=await publicBrowser.GetAsync("/Guias?rol=CIUDADANO"))Check(noSession.StatusCode==HttpStatusCode.Redirect,"Las guías de una interfaz exigen sesión");
    string[] guideButtons=["Obtener mi ubicación","Crear orden y reservar","Eliminar cuenta definitivamente","Confirmar atención"];
    string[] guideSearches=["UBICACION","RESERVAR","ELIMINAR","ATENCION"];
    for(int index=0;index<allRoles.Length;index++){
        using var guideBrowser=NewClient();guideBrowser.DefaultRequestHeaders.Add("X-Test-Role",allRoles[index]);
        int beforeGuide=api.Requests;
        var guideHtml=WebUtility.HtmlDecode(await guideBrowser.GetStringAsync("/Guias?rol="+allRoles[index]));
        Check(guideHtml.Contains("Guías de uso")&&guideHtml.Contains(guideButtons[index])&&guideHtml.Contains("Antes de usarlo")&&guideHtml.Contains("Qué ocurre"),$"Guía {allRoles[index]} explica sus controles, requisitos y resultados");
        Check(guideHtml.Contains(registry.Buscar(allRoles[index])!.Interfaz.CssClase),$"Guía {allRoles[index]} conserva el aspecto de su interfaz");
        var filtered=WebUtility.HtmlDecode(await guideBrowser.GetStringAsync("/Guias?rol="+allRoles[index]+"&buscar="+guideSearches[index]));
        Check(filtered.Contains(guideButtons[index]),$"Guía {allRoles[index]} permite buscar sin distinguir mayúsculas ni acentos");
        var empty=WebUtility.HtmlDecode(await guideBrowser.GetStringAsync("/Guias?rol="+allRoles[index]+"&buscar=zzzzsincoincidencias"));
        Check(empty.Contains("No hay explicaciones que coincidan"),$"Guía {allRoles[index]} explica una búsqueda sin resultados");
        using(var otherGuide=await guideBrowser.GetAsync("/Guias?rol="+allRoles[(index+1)%allRoles.Length]))Check(otherGuide.StatusCode==HttpStatusCode.Forbidden,"No se abre una guía de un rol no asignado");
        Check(api.Requests==beforeGuide,$"Guía {allRoles[index]} funciona sin consultar ni modificar la API");
    }
    using var mixedGuide=NewClient();
    using(var login=await Login(mixedGuide,"CIUDADANO","PERSONAL_ALCALDIA")){}
    using(var chosen=await Choose(mixedGuide,"CIUDADANO")){}
    var municipalGuide=WebUtility.HtmlDecode(await mixedGuide.GetStringAsync("/Guias?rol=PERSONAL_ALCALDIA"));
    Check(municipalGuide.Contains("portal-alcaldia")&&municipalGuide.Contains("Crear orden y reservar"),"Una cuenta con varios roles ve la guía elegida con su contexto correcto");
    using(var root=await mixedGuide.GetAsync("/"))Check(root.Headers.Location?.ToString()=="/Ciudadano","Consultar una guía no cambia la interfaz seleccionada");
    Console.WriteLine($"{checks} comprobaciones MVC correctas; API simulada, sin modificar cuentas reales.");
}finally{await app.StopAsync();}

sealed class TestIdentity(IOptionsMonitor<AuthenticationSchemeOptions> options,ILoggerFactory logger,UrlEncoder encoder)
    :AuthenticationHandler<AuthenticationSchemeOptions>(options,logger,encoder)
{
    protected override Task<AuthenticateResult> HandleAuthenticateAsync(){
        var role=Request.Headers["X-Test-Role"].ToString();
        if(string.IsNullOrEmpty(role))return Task.FromResult(AuthenticateResult.NoResult());
        var identity=new ClaimsIdentity([new(ClaimTypes.NameIdentifier,"1"),new(ClaimTypes.Name,"Administrador de prueba"),new(ClaimTypes.Role,role)],Scheme.Name);
        return Task.FromResult(AuthenticateResult.Success(new AuthenticationTicket(new ClaimsPrincipal(identity),Scheme.Name)));
    }
}
sealed class FakeApi:HttpMessageHandler
{
    public bool Duplicate{get;set;}
    public int Requests{get;private set;}
    public JsonElement LastBody{get;private set;}
    public string? LastPath{get;private set;}
    public HttpMethod? LastMethod{get;private set;}
    public bool UnitBusy{get;set;}
    public int UnitChanges{get;private set;}
    public int ReportDeletions{get;private set;}
    public string? LastQuery{get;private set;}
    public bool PanelUnavailable{get;set;}
    public bool NoOperationalUsers{get;set;}
    public string[] LoginRoles{get;set;}=["ADMINISTRADOR"];
    public bool RejectProfile{get;set;}
    public bool ExpireSession{get;set;}
    public bool LinkedDeletion{get;set;}
    public int DeleteRequests{get;private set;}
    public int ReportRequests{get;private set;}
    public string? LastIdempotencyKey{get;private set;}
    private static Orden TestOrder=>new(31,11,"Incidente de prueba","EN_ATENCION","Alumbrado",1,"Cuadrilla",1,"Unidad de prueba","MANTENIMIENTO","Revisar luminaria dañada","ASIGNADA",null,-17.7833,-63.1821,"2026-11-25T12:00:00Z",null,7,"EN_BANDEJA");
    protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request,CancellationToken ct){
        Requests++;
        LastPath=request.RequestUri?.AbsolutePath;
        LastMethod=request.Method;
        LastQuery=request.RequestUri?.Query;
        LastIdempotencyKey=request.Headers.TryGetValues("Idempotency-Key",out var keys)?keys.Single():null;
        if(LastPath=="/api/auth/login")return new(HttpStatusCode.OK){Content=JsonContent.Create(new{token="test-token",idUsuario=1,nombre="Usuario de prueba",roles=LoginRoles})};
        if(request.Headers.Authorization?.Parameter!="test-token")throw new InvalidOperationException("Falta autenticación con la API");
        if(ExpireSession)return new(HttpStatusCode.Unauthorized){Content=JsonContent.Create(new{detalle="Sesión vencida."})};
        if(LastPath=="/api/auth/me")return RejectProfile?new(HttpStatusCode.Forbidden){Content=JsonContent.Create(new{detalle="Perfil no autorizado."})}
            :new(HttpStatusCode.OK){Content=JsonContent.Create(new PerfilAcceso(1,"Usuario de prueba",LoginRoles.ToList(),LoginRoles.Contains("CIUDADANO")?1:0))};
        if(LastPath is "/api/admin/perfil" or "/api/alcaldia/perfil")return new(RejectProfile?HttpStatusCode.Forbidden:HttpStatusCode.OK){Content=JsonContent.Create(new{detalle="El perfil ya no está autorizado."})};
        if(LastPath=="/api/tipos-incidente")return new(HttpStatusCode.OK){Content=JsonContent.Create(new[]{new Tipo(1,"Alumbrado",true),new Tipo(2,"Infraestructura peligrosa",true),new Tipo(3,"Asalto",true),new Tipo(4,"Confrontamiento",true),new Tipo(5,"Manifestación",true),new Tipo(6,"Accidente de tránsito",true),new Tipo(7,"Otros",true),new Tipo(8,"Tipo inactivo",false)})};
        if(LastPath=="/api/mapa/resumen")return new(HttpStatusCode.OK){Content=JsonContent.Create(new MapaCiudadano([],0,7,DateTimeOffset.UtcNow.AddDays(-7),DateTimeOffset.UtcNow))};
        if(request.Method==HttpMethod.Get&&LastPath=="/api/unidades")return new(HttpStatusCode.OK){Content=JsonContent.Create(new[]{new Unidad(1,"Sector 1",true,[new UsuarioOperativo(42,"Luis Operativo",1,"Sector 1"),new UsuarioOperativo(43,"Marta Inactiva",1,"Sector 1")]),new Unidad(2,"Sector 2",true,[])})};
        if(request.Method==HttpMethod.Get&&LastPath=="/api/moderacion/reportes")return new(HttpStatusCode.OK){Content=JsonContent.Create(new[]{new ReporteModeracion(10,"Alumbrado","Reporte pendiente de prueba","PENDIENTE_VALIDACION",0,0,41,false),new ReporteModeracion(11,"Alumbrado","Reporte en atención","EN_ATENCION",1,0,41,false),new ReporteModeracion(12,"Alumbrado","Reporte cerrado de prueba","ATENDIDO",1,0,41,false)})};
        if(LastPath=="/api/unidades/usuarios-operativos")return new(HttpStatusCode.OK){Content=JsonContent.Create(NoOperationalUsers?Array.Empty<UsuarioOperativo>():new[]{new UsuarioOperativo(41,"Ana <operativa>",null,null),new UsuarioOperativo(42,"Luis Operativo",1,"Sector 1")})};
        if(LastPath=="/api/operativa/ordenes")return new(HttpStatusCode.OK){Content=JsonContent.Create(new[]{TestOrder,TestOrder with{Id=32,EstadoOrden="ATENDIDA",Estado="ATENDIDO",Resultado="Ronda finalizada",EstadoNotificacion="LEIDA",CierreUtc="2026-11-29T12:00:00Z"}})};
        if(request.Method==HttpMethod.Get&&LastPath=="/api/reportes")return new(HttpStatusCode.OK){Content=JsonContent.Create(new[]{
            new ReporteCiudadano(11,"Incidente con dos confirmaciones",DateTimeOffset.UtcNow,"PENDIENTE_VALIDACION",1,1,"Alumbrado",-17.7833,-63.1821){Confirmaciones=2,CiudadanosValidadores=["Ana <vecina>","Luis"]},
            new ReporteCiudadano(12,"Revisión administrativa positiva",DateTimeOffset.UtcNow,"VALIDADO",1,1,"Alumbrado",-17.7833,-63.1821){Confirmaciones=0,VerificacionAdministrador=new("Administrador revisor",true,DateTimeOffset.UtcNow)},
            new ReporteCiudadano(13,"Revisión administrativa negativa",DateTimeOffset.UtcNow,"RECHAZADO",1,1,"Alumbrado",-17.7833,-63.1821){Confirmaciones=0,VerificacionAdministrador=new("Administrador revisor",false,DateTimeOffset.UtcNow)},
            new ReporteCiudadano(14,"Reporte nuevo sin confirmaciones",DateTimeOffset.UtcNow,"PENDIENTE_VALIDACION",1,1,"Alumbrado",-17.7833,-63.1821){Confirmaciones=0}
        })};
        if(LastPath=="/api/territorio/cobertura")return new(HttpStatusCode.OK){Content=JsonContent.Create(new{type="FeatureCollection",features=Array.Empty<object>()})};
        if(LastPath is "/api/alcaldia/panel" or "/api/admin/panel"){
            if(PanelUnavailable)return new(HttpStatusCode.GatewayTimeout){Content=JsonContent.Create(new{detalle="No se pudo consultar el panorama. Vuelve a intentar."})};
            return new(HttpStatusCode.OK){Content=JsonContent.Create(new Resumen([
            new Fila(10,"Reporte pendiente de prueba","PENDIENTE_VALIDACION",DateTimeOffset.UtcNow,0,"Alumbrado",-17.7833,-63.1821),
            new Fila(11,"Reporte validado de prueba","VALIDADO",DateTimeOffset.UtcNow,1,"Alumbrado",-17.7834,-63.1822)
        ],[],"2026-11-20","2026-11-25"))};}
        if(request.Method==HttpMethod.Get&&LastPath=="/api/admin/usuarios/42")return new(HttpStatusCode.OK){Content=JsonContent.Create(new UsuarioAdministrado(42,"Cuenta de prueba","prueba@example.com",true,["CIUDADANO"],false))};
        if(request.Method==HttpMethod.Get)return new(HttpStatusCode.OK){Content=JsonContent.Create(Array.Empty<object>())};
        if(request.Method==HttpMethod.Delete&&LastPath!.StartsWith("/api/unidades/")){
            UnitChanges++;
            return UnitBusy?new(HttpStatusCode.Conflict){Content=JsonContent.Create(new{detalle="La unidad tiene órdenes activas. Finalízalas antes de eliminarla."})}:new(HttpStatusCode.NoContent);
        }
        LastBody=await request.Content!.ReadFromJsonAsync<JsonElement>(ct);
        if(request.Method==HttpMethod.Delete&&LastPath!.StartsWith("/api/admin/reportes/")){ReportDeletions++;return new(HttpStatusCode.NoContent);}
        if(LastPath=="/api/unidades/1/miembros")return new(HttpStatusCode.NoContent);
        if(LastPath=="/api/reportes"){ReportRequests++;return new(HttpStatusCode.Created){Content=JsonContent.Create(new ReporteCiudadano(11,"Incidente de prueba del ciudadano",DateTimeOffset.UtcNow,"PENDIENTE_VALIDACION",1,1,"Alumbrado",-17.7833,-63.1821))};}
        if(LastPath=="/api/operativa/ordenes/31/atender")return new(HttpStatusCode.OK){Content=JsonContent.Create(TestOrder with{EstadoOrden="ATENDIDA"})};
        if(request.Method==HttpMethod.Delete&&LastPath=="/api/admin/usuarios/42"){
            DeleteRequests++;
            return LinkedDeletion?new(HttpStatusCode.Conflict){Content=JsonContent.Create(new{detalle="La cuenta tiene actividad vinculada."})}:new(HttpStatusCode.NoContent);
        }
        if(LastPath=="/api/admin/reportes/10/verificacion")return new(HttpStatusCode.OK){Content=JsonContent.Create(new{estado="VALIDADO"})};
        if(LastPath!="/api/admin/usuarios")throw new InvalidOperationException("Endpoint de creación incorrecto");
        return Duplicate?new(HttpStatusCode.Conflict){Content=JsonContent.Create(new{detalle="El correo ya está registrado."})}
            :new(HttpStatusCode.Created){Content=JsonContent.Create(new{id=42,nombre="Cuenta de prueba",correo="prueba@example.com",activo=true,roles=new[]{"ADMINISTRADOR"},sancionado=false})};
    }
}
