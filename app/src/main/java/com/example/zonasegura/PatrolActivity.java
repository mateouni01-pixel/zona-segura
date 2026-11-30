package com.example.zonasegura;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import org.json.JSONArray;
import org.json.JSONObject;

/** Actor del diagrama: recibe órdenes de su unidad y registra el resultado de atención. */
public final class PatrolActivity extends AppCompatActivity {
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (!busy && dialog == null) load();
            timer.postDelayed(this, 30000);
        }
    };
    private LinearLayout list;
    private TextView status, metrics;
    private MaterialButton update, activeTab, closedTab;
    private JSONArray orders = new JSONArray();
    private boolean busy, closed;
    private AlertDialog dialog;

    @Override protected void onCreate(Bundle state) {
        InterfaceAppearance.apply(this);
        super.onCreate(state);
        if (!InterfaceNavigation.exigir(this, InterfazUsuario.OPERATIVA)) return;
        closed = state != null && state.getBoolean("closed");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout panel = column();
        panel.setPadding(dp(20), dp(20), dp(20), dp(24));
        scroll.addView(panel);
        scroll.setBackgroundColor(InterfaceAppearance.color(this, R.attr.civicColorBackground));
        setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        LinearLayout header = column();
        header.setPadding(dp(20), dp(22), dp(20), dp(22));
        header.setBackground(background(0xFF403324));
        panel.addView(header);
        text(header, "ZONA SEGURA · OPERACIONES", 13).setTextColor(0xFFFFD69E);
        TextView title = text(header, "Patrulla", 30);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(-1);
        ViewCompat.setAccessibilityHeading(title, true);
        text(header, "Órdenes e intervenciones de mi unidad", 16).setTextColor(-1);
        metrics = text(panel, "Consultando la bandeja…", 16);
        metrics.setPadding(0, dp(18), 0, dp(10));
        metrics.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout tabs = new LinearLayout(this);
        panel.addView(tabs);
        activeTab = button(tabs, "En atención", () -> { closed = false; display(); }, true);
        closedTab = button(tabs, "Atendidas", () -> { closed = true; display(); }, true);
        activeTab.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        closedTab.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        status = text(panel, "", 15);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        update = button(panel, "Actualizar bandeja", this::load, true);
        list = column();
        panel.addView(list);
        button(panel, "Cambiar interfaz", () -> InterfaceNavigation.selector(this), true);
        panel.addView(GuiaUsoActivity.boton(this, "UNIDAD_OPERATIVA"));
        button(panel, "Cerrar sesión", () -> {
            SessionStore.clear(this);
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
        }, true);
        load();
    }

    @Override protected void onResume() { super.onResume(); timer.postDelayed(refresh, 30000); }
    @Override protected void onPause() { timer.removeCallbacks(refresh); super.onPause(); }
    @Override protected void onDestroy() { timer.removeCallbacks(refresh); if (dialog != null) dialog.dismiss(); super.onDestroy(); }
    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putBoolean("closed", closed); }

    private void load() {
        if (busy) return;
        setBusy(true);
        status.setText("Actualizando las órdenes de tu unidad…");
        new Thread(() -> {
            try {
                JSONArray result = new JSONArray(ApiClient.call(this, "GET", "/api/operativa/ordenes", null));
                deliver(() -> { setBusy(false); orders = result; status.setText("Bandeja actualizada · revisión automática cada 30 s"); display(); });
            } catch (Exception error) {
                deliver(() -> { setBusy(false); status.setText("No se pudo actualizar la bandeja. " + error.getMessage()); });
            }
        }).start();
    }

    private void display() {
        list.removeAllViews();
        int assigned = 0, attended = 0, unread = 0, shown = 0;
        for (int index = 0; index < orders.length(); index++) {
            JSONObject order = orders.optJSONObject(index);
            if (order == null) continue;
            boolean done = "ATENDIDA".equals(order.optString("estadoOrden"));
            if (done) attended++; else assigned++;
            if ("EN_BANDEJA".equals(order.optString("estadoNotificacion"))) unread++;
            if (closed != done) continue;
            shown++;
            card(order, done);
        }
        metrics.setText(assigned + " en atención · " + attended + " atendidas · " + unread + " avisos sin leer");
        activeTab.setCheckable(true); closedTab.setCheckable(true);
        activeTab.setChecked(!closed); closedTab.setChecked(closed);
        activeTab.setText("En atención (" + assigned + ")"); closedTab.setText("Atendidas (" + attended + ")");
        if (shown == 0) text(list, closed ? "Todavía no hay intervenciones atendidas." : "Sin órdenes en atención. Las nuevas asignaciones de Alcaldía aparecerán aquí.", 16);
    }

    private void card(JSONObject order, boolean done) {
        LinearLayout card = column();
        card.setBackground(background(-1));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.setMargins(0, dp(12), 0, dp(4));
        list.addView(card, spacing);
        TextView heading = text(card, "Orden #" + order.optInt("id") + " · " + (done ? "Atendida" : "En atención"), 20);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        ViewCompat.setAccessibilityHeading(heading, true);
        text(card, order.optString("unidadNombre") + " · " + order.optString("recursoNombre"), 15);
        text(card, "Reporte #" + order.optInt("reporteId") + " · " + order.optString("tipoIncidenteNombre"), 16).setTypeface(Typeface.DEFAULT_BOLD);
        text(card, order.optString("descripcion"), 16);
        text(card, "Tipo de intervención: " + order.optString("tipoOrden").replace('_', ' '), 14);
        text(card, "Instrucciones", 15).setTypeface(Typeface.DEFAULT_BOLD);
        text(card, order.optString("instrucciones"), 16);
        if (Double.isFinite(order.optDouble("latitud")) && Double.isFinite(order.optDouble("longitud"))) {
            String point = order.optString("latitud") + "," + order.optString("longitud");
            text(card, "Ubicación: " + point, 14);
            button(card, "Abrir ubicación del incidente", () -> {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + point + "?q=" + point))); }
                catch (android.content.ActivityNotFoundException error) { status.setText("No hay una aplicación de mapas disponible."); }
            }, true);
        }
        if ("EN_BANDEJA".equals(order.optString("estadoNotificacion")) && order.optInt("avisoId") > 0) {
            text(card, "Nuevo aviso de Alcaldía", 14);
            button(card, "Confirmar lectura del aviso", () -> write("/api/operativa/avisos/" + order.optInt("avisoId") + "/leer", new JSONObject()), true);
        } else text(card, "Aviso leído", 14);
        if (!done && "ASIGNADA".equals(order.optString("estadoOrden")))
            button(card, "Registrar atención", () -> close(order), false);
        if (done) {
            text(card, "Resultado de la intervención", 15).setTypeface(Typeface.DEFAULT_BOLD);
            text(card, order.optString("resultado", ""), 16);
        }
    }

    private void close(JSONObject order) {
        EditText result = new EditText(this);
        result.setHint("Describe la intervención realizada (10–2000 caracteres)");
        result.setMinLines(4);
        result.setGravity(android.view.Gravity.TOP);
        result.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        result.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(2000)});
        LinearLayout form = column(); form.setPadding(dp(20), dp(8), dp(20), dp(8)); form.addView(result);
        dialog = new AlertDialog.Builder(this).setTitle("Atender orden #" + order.optInt("id"))
                .setMessage("Registra el resultado. Al confirmar se cierra la orden, el reporte queda atendido y el recurso vuelve a estar disponible.")
                .setView(form).setNegativeButton("Cancelar", null).setPositiveButton("Confirmar atención", null).create();
        dialog.setOnDismissListener(ignored -> dialog = null);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = result.getText().toString().trim();
            if (value.length() < 10 || value.length() > 2000) { result.setError("Describe el resultado con 10 a 2000 caracteres."); return; }
            try { write("/api/operativa/ordenes/" + order.optInt("id") + "/atender", new JSONObject().put("resultado", value)); }
            catch (org.json.JSONException error) { result.setError("Revisa el resultado ingresado."); }
        });
    }

    private void write(String path, JSONObject body) {
        if (busy) return;
        setBusy(true);
        if (dialog != null) { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false); dialog.setCancelable(false); dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false); }
        new Thread(() -> {
            try {
                ApiClient.call(this, "POST", path, body);
                deliver(() -> {
                    setBusy(false);
                    if (dialog != null) dialog.dismiss();
                    android.widget.Toast.makeText(this, "Operación guardada", android.widget.Toast.LENGTH_SHORT).show();
                    load();
                });
            } catch (Exception error) {
                deliver(() -> {
                    setBusy(false); status.setText(error.getMessage());
                    if (dialog != null) { dialog.setCancelable(true); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true); }
                    android.widget.Toast.makeText(this, error.getMessage(), android.widget.Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void setBusy(boolean value) { busy = value; update.setEnabled(!value); activeTab.setEnabled(!value); closedTab.setEnabled(!value); }
    private void deliver(Runnable action) { runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) action.run(); }); }
    private LinearLayout column() { LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); return box; }
    private GradientDrawable background(int color) { GradientDrawable shape = new GradientDrawable(); shape.setColor(color); shape.setCornerRadius(dp(16)); shape.setStroke(dp(1), InterfaceAppearance.color(this, R.attr.civicColorCardBorder)); return shape; }
    private TextView text(LinearLayout parent, String value, int size) {
        TextView label = new TextView(this); label.setText(value); label.setTextSize(size);
        label.setTextColor(InterfaceAppearance.color(this, R.attr.civicColorText));
        label.setPadding(0, dp(5), 0, dp(5)); parent.addView(label); return label;
    }
    private MaterialButton button(LinearLayout parent, String value, Runnable action, boolean outlined) {
        MaterialButton button = outlined ? new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle) : new MaterialButton(this);
        button.setText(value); button.setMinHeight(dp(48)); button.setOnClickListener(view -> { if (!busy) action.run(); });
        parent.addView(button, new LinearLayout.LayoutParams(-1, -2)); return button;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
