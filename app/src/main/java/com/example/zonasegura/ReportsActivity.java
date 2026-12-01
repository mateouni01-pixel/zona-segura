package com.example.zonasegura;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ReportsActivity extends AppCompatActivity {
    public static final String EXTRA_CREATE_REPORT = "createReport";
    private static final String DESCRIPTION_TEMPLATE = "Qué ocurrió: \nCuándo ocurrió: \nReferencia del lugar: ";
    private boolean creating;
    private TextView heading;
    private LinearLayout content;
    private TextView status;
    private Location location;
    private int citizenId;
    private int evidenceReport;
    private int historyRevision;
    private final androidx.activity.result.ActivityResultLauncher<android.content.Intent> createFromHistory =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && !creating) load();
            });
    private final androidx.activity.result.ActivityResultLauncher<String[]> photoPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                int id = evidenceReport;
                evidenceReport = 0;
                if (uri == null || id <= 0) return;
                status.setText("Subiendo fotografía…");
                new Thread(() -> {
                    try {
                        CommunityApi.call(this, false, "/api/reportes/" + id + "/foto", null, uri);
                        deliver(() -> status.setText("Fotografía adjuntada al reporte #" + id));
                    } catch (Exception e) {
                        deliver(() -> status.setText("No se confirmó la carga de la fotografía."));
                    }
                }).start();
            });
    private EditText draftField;
    private EditText otherTypeField;
    private String draftText = "";
    private String draftOtherType = "";
    private int draftType;
    private int historyFilter;
    private MaterialButton refresh;
    private android.location.LocationListener reportLocationListener;
    private final android.os.Handler gpsHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean foreground,gpsAttempted,gpsInProgress,gpsResumePending;
    private int gpsGeneration;
    private TextView gpsStatus;
    private TextView formStatus;
    private static final long MAX_FIX_AGE_MS=120000;
    private static final float MAX_ACCURACY_METERS=100;

    private final androidx.activity.result.ActivityResultLauncher<String[]> gpsPermission =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    permissions -> {if(foreground)readGps();else gpsResumePending=true;});

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        creating = state == null ? getIntent().getBooleanExtra(EXTRA_CREATE_REPORT, false)
                : state.getBoolean("creating");
        if (state != null) {
            draftText = state.getString("description", "");
            draftOtherType = state.getString("otherType", "");
            draftType = state.getInt("type");
            historyFilter = state.getInt("historyFilter");
            evidenceReport = state.getInt("evidenceReport");
            location = state.getParcelable("location");
        }
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18);
        content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);
        setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, creating ? bars.bottom : 0);
            return insets;
        });
        if (!creating) CitizenNavigation.attach(this, R.id.nav_reportes);
        scroll.setBackgroundColor(getColor(R.color.auth_background));
        heading = label(creating ? "Nuevo reporte" : getString(R.string.reports_title));
        heading.setTextSize(24);
        ViewCompat.setAccessibilityHeading(heading, true);
        heading.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        status = label("");
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout actions = new LinearLayout(this);
        content.addView(actions);
        navigation(actions, "Volver", this::finish);
        refresh = navigation(actions, "Actualizar", this::load);
        load();
        androidx.work.WorkManager.getInstance(this).getWorkInfosByTagLiveData("report-sync").observe(this,infos->{
            if (BuildConfig.OFFLINE_DEMO || creating || citizenId <= 0 || !refresh.isEnabled()) return;
            int revision = ++historyRevision;
            int owner = citizenId;
            new Thread(() -> {
                try {
                    JSONArray cached = new JSONArray(PendingReports.get(this)
                            .cached(getString(R.string.backend_base_url), owner, "history"));
                    deliver(() -> {
                        if (!creating && historyRevision == revision && citizenId == owner) {
                            show(new JSONArray(), cached);
                        }
                    });
                } catch (org.json.JSONException ignored) {}
            }).start();
        });
    }

    private void load() {
        historyRevision++;
        String token = SessionStore.load(this);
        if (token == null) {
            finish();
            return;
        }
        refresh.setEnabled(false);
        status.setText("Cargando reportes y pendientes locales…");
        clearResults();
        new Thread(() -> {
            try {
                PendingReports db=PendingReports.get(this);
                String backend=getString(R.string.backend_base_url);
                AuthApi.Profile profile;
                boolean offline=false;
                try{profile=AuthApi.profile(getString(R.string.api_base_url),token);}
                catch(IOException e){profile=SessionStore.offlineProfile(this);offline=true;}
                if(profile.status>=500){profile=SessionStore.offlineProfile(this);offline=true;}
                if(profile.status==401 || profile.status==403){SessionStore.clear(this);showError("Inicia sesión nuevamente para acceder a tus reportes.");return;}
                if (profile.status != 200 || !profile.hasRole("CIUDADANO")) {
                    showError("No se pudo verificar la sesión ciudadana.");
                    return;
                }
                if (profile.citizenId <= 0) {
                    showError("El servidor de sesión debe devolver el identificador ciudadano.");
                    return;
                }
                if(!offline)SessionStore.remember(this,profile);
                int owner=profile.citizenId;
                JSONArray types=new JSONArray(),reports=new JSONArray();
                try{
                    if(offline)throw new IOException();
                    if(creating){types=new JSONArray(request("/api/tipos-incidente",null));db.cache(backend,0,"types",types.toString());}
                    else {reports=new JSONArray(request("/api/reportes",null));db.cache(backend,owner,"history",reports.toString());}
                }catch(IOException e){offline=true;types=new JSONArray(db.cached(backend,0,"types"));reports=new JSONArray(db.cached(backend,owner,"history"));}
                JSONArray shownTypes=types,shownReports=reports;boolean local=offline;
                ReportSyncWorker.resume(this,false);
                deliver(() -> {
                    refresh.setEnabled(true);
                    citizenId = owner;
                    show(shownTypes, shownReports);
                    status.setText(local?"Modo local. Los reportes pendientes se enviarán al recuperar la conexión y una sesión válida.":"Datos actualizados. Los pendientes se sincronizan automáticamente.");
                });
            } catch (Exception error) {
                showError("No se pudieron consultar los reportes. Revisa la conexión con la API.");
            }
        }).start();
    }

    private void rememberDraft() {
        if (draftField != null) draftText = draftField.getText().toString();
        if (otherTypeField != null) draftOtherType = otherTypeField.getText().toString();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        rememberDraft();
        state.putBoolean("creating", creating);
        state.putString("description", draftText);
        state.putString("otherType", draftOtherType);
        state.putInt("type", draftType);
        state.putInt("historyFilter", historyFilter);
        state.putInt("evidenceReport", evidenceReport);
        state.putParcelable("location", location);
    }

    private void clearResults() {
        rememberDraft();
        draftField = null;
        otherTypeField = null;
        gpsStatus = null;
        formStatus = null;
        if (content.getChildCount() > 3) content.removeViews(3, content.getChildCount() - 3);
    }

    private void showCreateForm(ArrayList<String> names, ArrayList<Integer> ids) {
        boolean preview = BuildConfig.OFFLINE_DEMO;
        LinearLayout intro = formCard(R.color.auth_brand_surface);
        formText(intro, "Reporte comunitario", 16, true);
        formText(intro, "Describe lo ocurrido y evita incluir datos personales de terceros.", 14, false);

        LinearLayout gps = formCard(R.color.white);
        formText(gps, "Ubicación GPS", 16, true);
        gpsStatus = formText(gps, location == null
                ? "La ubicación se captura automáticamente al abrir el formulario."
                : "Ubicación capturada · Precisión aproximada ±" + Math.round(location.getAccuracy()) + " m.", 14, false);
        gpsStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        MaterialButton locate = formAction(gps, "Actualizar ubicación");
        if (preview) {
            gpsStatus.setText("Vista local · La precisión y el distrito se muestran al capturar el GPS.");
            locate.setEnabled(false);
        } else {
            locate.setOnClickListener(view -> requestGps());
            if (foreground && location == null && !gpsAttempted) requestGps();
        }

        TextView typeTitle = label("Tipo de incidente *");
        typeTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        ViewCompat.setAccessibilityHeading(typeTitle, true);
        ChipGroup types = new ChipGroup(this);
        types.setSingleSelection(true);
        types.setSelectionRequired(true);
        types.setChipSpacingHorizontal(dp(8));
        types.setChipSpacingVertical(dp(4));
        content.addView(types);
        for (int index = 0; index < ids.size(); index++) {
            int id = ids.get(index);
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setText(names.get(index));
            chip.setTag(id);
            chip.setCheckable(true);
            chip.setEnsureMinTouchTargetSize(true);
            chip.setChipBackgroundColor(new android.content.res.ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[0]},
                    new int[]{getColor(R.color.auth_brand_surface), getColor(R.color.white)}));
            types.addView(chip);
            if (draftType == id) types.check(chip.getId());
            chip.setOnCheckedChangeListener((view, checked) -> {
                if (checked) draftType = id;
            });
        }
        if (!ids.contains(draftType)) draftType = 0;

        LinearLayout otherCard = formCard(R.color.white);
        TextView otherLabel = formText(otherCard, "Especifica el tipo de incidente *", 16, true);
        EditText otherType = new EditText(this);
        otherTypeField = otherType;
        otherType.setId(View.generateViewId());
        otherLabel.setLabelFor(otherType.getId());
        otherType.setHint("Escribe qué tipo de incidente ocurrió");
        otherType.setSingleLine(true);
        otherType.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        otherType.setText(draftOtherType);
        otherType.setBackground(formSurface(R.color.auth_field_surface, 12));
        otherType.setPadding(dp(12), dp(12), dp(12), dp(12));
        otherCard.addView(otherType, new LinearLayout.LayoutParams(-1, -2));
        Runnable updateOtherType = () -> {
            int selected = ids.indexOf(draftType);
            boolean other = selected >= 0 && "Otros".equalsIgnoreCase(names.get(selected).trim());
            otherCard.setVisibility(other ? View.VISIBLE : View.GONE);
            otherType.setEnabled(other);
        };
        types.setOnCheckedStateChangeListener((group, checked) -> {
            if (!checked.isEmpty()) draftType = (Integer) group.findViewById(checked.get(0)).getTag();
            updateOtherType.run();
        });
        updateOtherType.run();

        LinearLayout details = formCard(R.color.white);
        TextView descriptionLabel = formText(details, "Descripción del hecho *", 16, true);
        EditText description = new EditText(this);
        draftField = description;
        description.setId(View.generateViewId());
        descriptionLabel.setLabelFor(description.getId());
        description.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        description.setHint("¿Qué ocurrió? Describe el hecho.");
        description.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});
        description.setText(draftText);
        description.setMinLines(4);
        description.setGravity(android.view.Gravity.TOP);
        description.setBackground(formSurface(R.color.auth_field_surface, 12));
        description.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams field = new LinearLayout.LayoutParams(-1, -2);
        field.topMargin = dp(8);
        details.addView(description, field);
        TextView count = formText(details, description.length() + " / 2000", 13, false);
        count.setGravity(android.view.Gravity.END);
        description.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int length) {
                count.setText(text.length() + " / 2000");
            }
            @Override public void afterTextChanged(android.text.Editable text) {}
        });
        MaterialButton template = formAction(details, "Plantilla rápida");
        template.setOnClickListener(view -> {
            if (description.length() == 0) {
                description.setText(DESCRIPTION_TEMPLATE);
                description.setSelection("Qué ocurrió: ".length());
            }
            description.requestFocus();
        });

        label("El reporte pasará a validación comunitaria cuando el servidor lo reciba.");
        formStatus = label("");
        formStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        formStatus.setVisibility(View.GONE);
        MaterialButton send = button("Guardar y enviar reporte", null);
        if (preview) {
            send.setOnClickListener(view -> submissionStatus("Vista local. Los reportes de muestra no se envían."));
        } else {
            send.setOnClickListener(view -> {
                if (!ids.contains(draftType)) {
                    submissionStatus("Selecciona un tipo de incidente.");
                    return;
                }
                String text = description.getText().toString().trim();
                if (text.length() < 10 || text.equals(DESCRIPTION_TEMPLATE.trim())) {
                    description.setError("Describe el incidente con al menos 10 caracteres.");
                    description.requestFocus();
                    return;
                }
                if ("Otros".equalsIgnoreCase(names.get(ids.indexOf(draftType)).trim())) {
                    String customType = otherType.getText().toString().trim();
                    if (customType.isEmpty()) {
                        otherType.setError("Especifica el tipo de incidente.");
                        otherType.requestFocus();
                        return;
                    }
                    text = "Otros: " + customType + "\n\n" + text;
                    if (text.length() > 2000) {
                        description.setError("El tipo escrito y la descripción deben sumar como máximo 2000 caracteres.");
                        description.requestFocus();
                        return;
                    }
                }
                submit(send, draftType, text);
            });
        }
    }

    private LinearLayout formCard(int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(formSurface(color, 16));
        card.setPadding(dp(16), dp(14), dp(16), dp(12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        content.addView(card, params);
        return card;
    }

    private android.graphics.drawable.GradientDrawable formSurface(int color, int radius) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(getColor(color));
        background.setCornerRadius(dp(radius));
        return background;
    }

    private TextView formText(LinearLayout parent, String text, int size, boolean title) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(getColor(title ? R.color.login_primary : R.color.login_text));
        if (title) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private MaterialButton formAction(LinearLayout parent, String title) {
        MaterialButton action = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        action.setText(title);
        parent.addView(action, new LinearLayout.LayoutParams(-1, -2));
        return action;
    }

    private void submissionStatus(String message) {
        TextView target = formStatus == null ? status : formStatus;
        target.setText(message);
        target.setVisibility(View.VISIBLE);
    }

    private void show(JSONArray types, JSONArray reports) {
        clearResults();
        ArrayList<String> names = new ArrayList<>();
        ArrayList<Integer> ids = new ArrayList<>();
        for (int index = 0; index < types.length(); index++) {
            JSONObject type = types.optJSONObject(index);
            if (type != null && type.optBoolean("activo") && type.optInt("id") > 0) {
                names.add(type.optString("nombre"));
                ids.add(type.optInt("id"));
            }
        }
        if (creating && !ids.isEmpty()) {
            showCreateForm(names, ids);
        } else if (creating) {
            label("No hay tipos de incidente guardados. Conéctate una vez y pulsa Actualizar para descargar el catálogo.");
        }
        if (creating) return;
        showHistory(reports);
    }

    private void showHistory(JSONArray reports) {
        ArrayList<JSONObject> owned = new ArrayList<>();
        int closed = 0;
        for (int index = 0; index < reports.length(); index++) {
            JSONObject report = reports.optJSONObject(index);
            if (report == null || report.optInt("ciudadanoId") != citizenId) continue;
            owned.add(report);
            if (isClosed(report)) closed++;
        }

        LinearLayout summary = formCard(R.color.white);
        formText(summary, "Tus aportes vecinales", 19, true);
        formText(summary, owned.size() + (owned.size() == 1 ? " reporte registrado" : " reportes registrados")
                + " · " + closed + (closed == 1 ? " cerrado" : " cerrados"), 14, false);

        ChipGroup filters = new ChipGroup(this);
        filters.setSingleSelection(true);
        filters.setSelectionRequired(true);
        LinearLayout.LayoutParams filterParams = new LinearLayout.LayoutParams(-1, -2);
        filterParams.topMargin = dp(12);
        content.addView(filters, filterParams);
        String[] labels = {"Todos · " + owned.size(), "En proceso · " + (owned.size() - closed), "Cerrados · " + closed};
        int[] filterIds = new int[labels.length];
        for (int index = 0; index < labels.length; index++) {
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            filterIds[index] = chip.getId();
            chip.setText(labels[index]);
            chip.setCheckable(true);
            chip.setEnsureMinTouchTargetSize(true);
            chip.setChipBackgroundColor(new android.content.res.ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[0]},
                    new int[]{getColor(R.color.auth_brand_surface), getColor(R.color.white)}));
            filters.addView(chip);
        }

        var pending = PendingReports.get(this).list(getString(R.string.backend_base_url), citizenId);
        if (!pending.isEmpty()) {
            LinearLayout local = formCard(R.color.white);
            formText(local, "Guardados en este dispositivo", 16, true);
            for (PendingReports.Item item : pending) {
                try {
                    JSONObject body = new JSONObject(item.payload);
                    formText(local, body.optString("descripcion"), 15, false);
                    formText(local, item.state.replace('_', ' ') + " · " + item.message, 13, false);
                } catch (org.json.JSONException ignored) {
                    formText(local, "Reporte local sin descripción disponible", 14, false);
                }
            }
            formAction(local, "Sincronizar pendientes").setOnClickListener(view -> {
                ReportSyncWorker.resume(this, true);
                load();
            });
        }

        button("+ Nuevo reporte", () -> createFromHistory.launch(
                new android.content.Intent(this, ReportsActivity.class)
                        .putExtra(EXTRA_CREATE_REPORT, true).putExtra("returnToHistory", true)));

        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        content.addView(cards);
        filters.check(filterIds[historyFilter]);
        renderHistory(cards, owned);
        filters.setOnCheckedStateChangeListener((group, selected) -> {
            if (selected.isEmpty()) return;
            int checked = selected.get(0);
            historyFilter = checked == filterIds[1] ? 1 : checked == filterIds[2] ? 2 : 0;
            renderHistory(cards, owned);
        });
    }

    private void renderHistory(LinearLayout cards, ArrayList<JSONObject> reports) {
        cards.removeAllViews();
        for (JSONObject report : reports) {
            if ((historyFilter == 1 && isClosed(report)) || (historyFilter == 2 && !isClosed(report))) continue;
            addReportCard(cards, report);
        }
        if (cards.getChildCount() == 0) {
            TextView empty = formText(cards, historyFilter == 0 ? "Todavía no tienes reportes registrados."
                    : "No hay reportes en este filtro.", 15, false);
            empty.setPadding(0, dp(16), 0, dp(16));
        }
    }

    private static boolean isClosed(JSONObject report) {
        String state = report.optString("estado");
        return state.equals("ATENDIDO") || state.equals("RECHAZADO");
    }

    private void addReportCard(LinearLayout cards, JSONObject report) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(formSurface(R.color.white, 16));
        card.setPadding(dp(16), dp(14), dp(16), dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(10);
        cards.addView(card, params);

        String raw = report.optString("estado");
        String state = raw.isEmpty() ? "Estado desconocido" : raw.substring(0, 1)
                + raw.substring(1).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        String date = report.optString("fechaRegistroUtc", report.optString("fechaHora"));
        if (date.length() >= 10) date = date.substring(0, 10);
        String reference = "#" + report.optInt("id") + (date.isEmpty() ? "" : " · " + date);
        formText(card, reference, 13, false);
        TextView badge = formText(card, state, 13, true);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-2, -2);
        badgeParams.topMargin = dp(5);
        badge.setLayoutParams(badgeParams);
        badge.setBackground(formSurface(raw.equals("RECHAZADO") ? R.color.report_badge_rejected
                : raw.equals("PENDIENTE_VALIDACION") ? R.color.auth_selector_surface : R.color.auth_brand_surface, 12));
        if (raw.equals("RECHAZADO")) badge.setTextColor(getColor(R.color.citizen_logout));
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));

        String titleText = report.optString("tipoIncidenteNombre", "Reporte");
        TextView title = formText(card, titleText, 19, true);
        title.setPadding(0, dp(8), 0, dp(6));
        title.setTextColor(getColor(R.color.login_text));
        TextView detail = formText(card, report.optString("descripcion"), 15, false);
        detail.setBackground(formSurface(R.color.auth_field_surface, 10));
        detail.setPadding(dp(10), dp(8), dp(10), dp(8));
        detail.setMaxLines(3);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);


        StringBuilder summary = new StringBuilder();
        if (report.has("confirmaciones")) {
            int count = report.optInt("confirmaciones");
            summary.append(count).append(count == 1 ? " ciudadano confirmó" : " ciudadanos confirmaron")
                    .append(" · Se requieren ").append(report.optInt("confirmacionesRequeridas", 3));
            JSONArray voters = report.optJSONArray("ciudadanosValidadores");
            if (voters != null) for (int index = 0; index < voters.length(); index++)
                summary.append("\n• ").append(voters.optString(index));
            if (count == 0) summary.append("\nAún no hay confirmaciones ciudadanas.");
            JSONObject review = report.optJSONObject("verificacionAdministrador");
            if (review != null) {
                summary.append(review.optBoolean("confirma") ? "\nValidado por administrador: " : "\nRechazado por administrador: ")
                        .append(review.optString("nombre"));
            } else if (count >= report.optInt("confirmacionesRequeridas", 3)) {
                summary.append("\nValidación comunitaria alcanzada. Sin revisión administrativa registrada.");
            } else summary.append("\nSin revisión administrativa registrada.");
        } else summary.append("Actualiza con conexión para consultar las validaciones del reporte.");
        TextView validation = formText(card, summary.toString(), 14, false);
        validation.setTextSize(15);
        validation.setTextColor(getColor(R.color.login_text));
        validation.setPadding(0, dp(12), 0, dp(8));


        MaterialButton open = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        open.setText("Ver estado");
        open.setOnClickListener(view -> {
            String message = reference + "\n" + state + "\n\n" + report.optString("descripcion");
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(titleText)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        });
        card.addView(open);
        if (!BuildConfig.OFFLINE_DEMO) {
            MaterialButton photo = formAction(card, "Adjuntar fotografía");
            photo.setOnClickListener(view -> {
                evidenceReport = report.optInt("id");
                photoPicker.launch(new String[]{"image/*"});
            });
        }
    }

    private void requestGps(){
        if (BuildConfig.OFFLINE_DEMO) return;
        if(!foreground){gpsResumePending=true;return;}
        gpsAttempted=true;
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)
            gpsPermission.launch(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION});
        else readGps();
    }

    private void gpsMessage(String text){if(gpsStatus!=null)gpsStatus.setText(text);}

    private static boolean usableLocation(Location fix){
        if(fix==null||!Double.isFinite(fix.getLatitude())||!Double.isFinite(fix.getLongitude())||!fix.hasAccuracy()||!Float.isFinite(fix.getAccuracy())||fix.getAccuracy()<=0||fix.getAccuracy()>MAX_ACCURACY_METERS)return false;
        long age=(android.os.SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos())/1000000;
        return age>=0&&age<=MAX_FIX_AGE_MS;
    }

    @SuppressLint("MissingPermission")
    private void readGps() {
        cancelGps();
        location = null;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            gpsMessage("Concede permiso de ubicación precisa y pulsa Actualizar ubicación.");
            return;
        }
        LocationManager manager = getSystemService(LocationManager.class);
        gpsMessage("Buscando ubicación precisa… Puedes completar los datos mientras tanto.");
        gpsInProgress=true;
        int requestId=++gpsGeneration;
        try{
            ArrayList<String> providers=new ArrayList<>();
            Location bestCached=null;
            for(String provider:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
                if(!manager.getAllProviders().contains(provider)||!manager.isProviderEnabled(provider))continue;
                providers.add(provider);
                Location cached=manager.getLastKnownLocation(provider);
                // Includes recent positions obtained while viewing the map.
                if(usableLocation(cached)&&(android.os.SystemClock.elapsedRealtimeNanos()-cached.getElapsedRealtimeNanos())/1000000<=30000
                        &&(bestCached==null||cached.getAccuracy()<bestCached.getAccuracy()))bestCached=cached;
            }
            if(providers.isEmpty()){
                cancelGps();gpsMessage("Activa la ubicación del teléfono y pulsa Actualizar ubicación.");return;
            }
            if(bestCached!=null){locationReady(bestCached);return;}
            reportLocationListener = new android.location.LocationListener() {
                @Override public void onLocationChanged(Location result) {
                    if(gpsInProgress&&gpsGeneration==requestId){
                        if(usableLocation(result))locationReady(result);
                        else gpsMessage("Afinando la ubicación… Se necesita una precisión de 100 m o mejor.");
                    }
                }
                @Override public void onStatusChanged(String provider, int state, Bundle extras) {}
                @Override public void onProviderEnabled(String provider) {}
                @Override public void onProviderDisabled(String provider) {}
            };
            // Keep listening to both sources until a usable fix arrives or the request expires.
            gpsHandler.postDelayed(()->{if(gpsInProgress&&gpsGeneration==requestId){cancelGps();gpsMessage("No se obtuvo una posición precisa. Acércate a un lugar abierto y pulsa Actualizar ubicación.");}},45000);
            for(String provider:providers)manager.requestLocationUpdates(provider,1000,0,reportLocationListener,getMainLooper());
        }catch(SecurityException|IllegalArgumentException exception){cancelGps();gpsMessage("El permiso o proveedor de ubicación cambió. Revisa el GPS y pulsa Actualizar ubicación.");}
    }

    private void locationReady(Location result) {
        if (isDestroyed()||!foreground){cancelGps();gpsAttempted=false;return;}
        cancelGps();
        location=null;
        if(!usableLocation(result)){gpsMessage("La posición no es reciente o su precisión supera 100 m. Pulsa Actualizar ubicación.");return;}
        try{
            int district=TerritorioCobertura.distrito(this,result.getLatitude(),result.getLongitude());
            if(district==0){gpsMessage("La ubicación está fuera de los distritos urbanos 1 al 12 de Santa Cruz de la Sierra.");return;}
            location=result;
            gpsMessage("Ubicación lista · Distrito "+district+" · Precisión aproximada ±"+Math.round(result.getAccuracy())+" m.");
        }catch(IOException exception){gpsMessage("No se pudo comprobar la cobertura territorial. Vuelve a abrir el formulario.");}
    }

    private void stopReportLocation() {
        if (reportLocationListener != null) {
            try{getSystemService(LocationManager.class).removeUpdates(reportLocationListener);}catch(SecurityException ignored){}
            reportLocationListener = null;
        }
    }

    private void cancelGps(){gpsGeneration++;gpsInProgress=false;gpsHandler.removeCallbacksAndMessages(null);stopReportLocation();}
    @Override protected void onResume(){super.onResume();foreground=true;if(location!=null&&!usableLocation(location)){location=null;gpsAttempted=false;}if(gpsResumePending){gpsResumePending=false;gpsAttempted=true;readGps();}else if(creating&&draftField!=null&&location==null&&!gpsAttempted)requestGps();}
    @Override protected void onStop(){foreground=false;if(gpsInProgress)gpsAttempted=false;cancelGps();super.onStop();}
    @Override protected void onDestroy(){cancelGps();super.onDestroy();}

    private void submit(MaterialButton send, int type, String description) {
        if (description.length() < 10 || description.length() > 2000
                || description.equals(DESCRIPTION_TEMPLATE.trim()) || location == null) {
            submissionStatus("Describe lo ocurrido (entre 10 y 2000 caracteres) y captura la ubicación.");
            return;
        }
        if(!usableLocation(location)){location=null;submissionStatus("La ubicación venció o no es precisa. Actualízala antes de guardar.");requestGps();return;}
        try{if(TerritorioCobertura.distrito(this,location.getLatitude(),location.getLongitude())==0){submissionStatus("Solo se admiten incidentes dentro de los distritos urbanos 1 al 12.");return;}}
        catch(IOException exception){submissionStatus("No se pudo comprobar la cobertura territorial.");return;}
        if (SessionStore.load(this) == null) {
            finish();
            return;
        }
        send.setEnabled(false);
        refresh.setEnabled(false);
        Location position = location;
        submissionStatus("Guardando reporte en este dispositivo…");
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("descripcion", description)
                        .put("tipoIncidenteId", type)
                        .put("latitud", position.getLatitude())
                        .put("longitud", position.getLongitude());
                String id=PendingReports.get(this).enqueue(getString(R.string.backend_base_url),citizenId,body);
                try{ReportSyncWorker.schedule(this,id);}catch(Exception ignored){/* La fila durable se reprograma al abrir la cuenta. */}
                deliver(() -> {
                    android.widget.Toast.makeText(this, "Guardado localmente. Se confirmará cuando el servidor lo reciba.", android.widget.Toast.LENGTH_LONG).show();
                    if (getIntent().getBooleanExtra("returnToHistory", false)) {
                        setResult(RESULT_OK);
                        finish();
                        return;
                    }
                    location = null;
                    gpsAttempted=false;
                    draftField = null;
                    draftText = "";
                    otherTypeField = null;
                    draftOtherType = "";
                    draftType = 0;
                    creating = false;
                    getIntent().putExtra(EXTRA_CREATE_REPORT, false);
                    heading.setText(R.string.reports_title);
                    CitizenNavigation.attach(this, R.id.nav_reportes);
                    ViewCompat.requestApplyInsets(content);
                    load();
                });
            } catch (Exception error) {
                deliver(() -> {
                    send.setEnabled(true);
                    refresh.setEnabled(true);
                    submissionStatus("No se pudo guardar el reporte localmente. Conserva los datos e inténtalo otra vez.");
                });
            }
        }).start();
    }

    private String request(String path, JSONObject body) throws IOException {
        if (BuildConfig.OFFLINE_DEMO) {
            if (body != null) throw new IOException("Vista previa local");
            if (path.equals("/api/tipos-incidente")) {
                return CommunityApi.previewTypes();
            }
            return "[{\"id\":2841,\"ciudadanoId\":1,\"tipoIncidenteNombre\":\"Alumbrado público\",\"descripcion\":\"Luminaria apagada junto al ingreso de la plaza.\",\"estado\":\"PENDIENTE_VALIDACION\",\"fechaRegistroUtc\":\"2026-11-28\"},"
                    + "{\"id\":2790,\"ciudadanoId\":1,\"tipoIncidenteNombre\":\"Riesgo vial\",\"descripcion\":\"Semáforo intermitente en una avenida con cruces peatonales.\",\"estado\":\"EN_ATENCION\",\"fechaRegistroUtc\":\"2026-11-22\"},"
                    + "{\"id\":2655,\"ciudadanoId\":1,\"tipoIncidenteNombre\":\"Alumbrado público\",\"descripcion\":\"Falla de iluminación en un paso peatonal.\",\"estado\":\"ATENDIDO\",\"fechaRegistroUtc\":\"2026-11-19\"}]";
        }
        String base = getString(R.string.reports_api_url);
        if (base.isEmpty()) throw new IOException("API de reportes sin configurar");
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        try {
            String token = SessionStore.load(this);
            if (token == null) throw new IOException("Inicia sesión nuevamente.");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int response = connection.getResponseCode();
            if (response == 401) {
                SessionStore.clear(this);
                deliver(() -> {
                    startActivity(new android.content.Intent(this, MainActivity.class)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK));
                });
            }
            if (response != (body == null ? 200 : 201)) throw new IOException("HTTP " + response);
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private void deliver(Runnable action) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) action.run();
        });
    }

    private void showError(String message) {
        deliver(() -> {
            refresh.setEnabled(true);
            status.setText(message);
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private MaterialButton navigation(LinearLayout row, String title, Runnable action) {
        MaterialButton button = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setText(title);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginEnd(dp(6));
        row.addView(button, params);
        return button;
    }

    private TextView label(String message) {
        TextView label = new TextView(this);
        label.setText(message);
        label.setTextSize(16);
        label.setLineSpacing(dp(3), 1f);
        label.setTextColor(getColor(R.color.login_text));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(12), 0, dp(6));
        content.addView(label, params);
        return label;
    }

    private MaterialButton button(String title, Runnable action) {
        MaterialButton button = new MaterialButton(this);
        button.setText(title);
        button.setCornerRadius(dp(14));
        button.setMinHeight(dp(52));
        button.setAllCaps(false);
        if (action != null) button.setOnClickListener(view -> action.run());
        content.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }
}
