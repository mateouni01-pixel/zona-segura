package com.example.zonasegura;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.io.IOException;

public class HomeActivity extends AppCompatActivity {
    private TextView status;
    private MaterialButton retryButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if(!InterfaceNavigation.exigir(this,InterfazUsuario.CIUDADANO))return;
        setContentView(R.layout.activity_home);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.homeRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            boolean hasNavigation = findViewById(R.id.homeActions).getVisibility() == View.VISIBLE;
            view.setPadding(bars.left, bars.top, bars.right, hasNavigation ? 0 : bars.bottom);
            return insets;
        });

        status = findViewById(R.id.homeStatus);
        retryButton = findViewById(R.id.retryButton);
        retryButton.setOnClickListener(view -> checkSession());
        findViewById(R.id.homeMap).setOnClickListener(view -> openMap());
        findViewById(R.id.homeValidate).setOnClickListener(view ->
                startActivity(new Intent(this, CommunityActivity.class).putExtra("page", "Validar reportes")));
        findViewById(R.id.homeGuide).setOnClickListener(view ->
                GuiaUsoActivity.abrir(this, InterfazUsuario.CIUDADANO.rol));
        findViewById(R.id.createReportButton).setOnClickListener(view ->
                startActivity(new Intent(this, ReportsActivity.class)
                        .putExtra(ReportsActivity.EXTRA_CREATE_REPORT, true)));
        findViewById(R.id.reportsButton).setOnClickListener(view ->
                startActivity(new Intent(this, ReportsActivity.class)));
        checkSession();
    }

    private void checkSession() {
        String token = SessionStore.load(this);
        if (token == null) {
            openLogin();
            return;
        }
        status.setText(R.string.home_checking);
        findViewById(R.id.homeActions).setVisibility(View.GONE);
        retryButton.setVisibility(View.GONE);
        new Thread(() -> {
            AuthApi.Profile profile;
            try {
                profile = AuthApi.profile(getString(R.string.api_base_url), token);
            } catch (IOException exception) {
                profile = new AuthApi.Profile(0, null, null);
            }
            boolean offline=profile.status==0 || profile.status>=500;
            if(offline)profile=SessionStore.offlineProfile(this);
            AuthApi.Profile result = profile;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (result.status == 200) {
                    if(!offline)SessionStore.remember(this,result);
                    if(!result.hasRole("CIUDADANO")){InterfaceNavigation.selector(this);return;}
                    TextView welcome = findViewById(R.id.homeWelcome);
                    String name = result.name == null ? "" : result.name.trim();
                    if (!name.isEmpty()) welcome.setText(getString(R.string.home_welcome, name));
                    String citizenRole = getString(R.string.home_role, "CIUDADANO");
                    status.setText(R.string.citizen_home_community);
                    if (result.hasRole("CIUDADANO")) {
                        View profileButton = findViewById(R.id.profileButton);
                        profileButton.setVisibility(View.VISIBLE);
                        profileButton.setOnClickListener(view -> showProfile(result.name, citizenRole));
                        findViewById(R.id.homeActions).setVisibility(View.VISIBLE);
                        CitizenNavigation.attach(this, R.id.nav_inicio);
                        ViewCompat.requestApplyInsets(findViewById(R.id.homeRoot));
                        ReportSyncWorker.resume(this,false);
                        if(offline)status.setText("Sin conexión. Puedes guardar reportes pendientes y consultar el historial local.");
                    }
                } else if (result.status == 401 || result.status == 403) {
                    SessionStore.clear(this);
                    openLogin();
                } else {
                    status.setText(R.string.home_connection_error);
                    retryButton.setVisibility(View.VISIBLE);
                }
            });
        }).start();
    }

    private void openMap() {
        startActivity(new Intent(this, RiskMapActivity.class));
    }

    private void showProfile(String name, String role) {
        String email = SessionStore.email(this);
        if (email.isEmpty()) {
            email = getString(BuildConfig.OFFLINE_DEMO
                    ? R.string.citizen_profile_sample_email : R.string.citizen_profile_email_unavailable);
        }
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.citizen_profile_title)
                .setMessage(getString(R.string.citizen_profile_details, name, role, email))
                .setNeutralButton(R.string.citizen_home_switch, (window, button) -> InterfaceNavigation.selector(this))
                .setNegativeButton(R.string.home_logout, (window, button) -> logout())
                .setPositiveButton(android.R.string.ok, null)
                .show();
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)
                .setTextColor(getColor(R.color.citizen_logout));
    }

    private void logout() {
        SessionStore.clear(this);
        openLogin();
    }

    private void openLogin() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
