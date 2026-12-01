package com.example.zonasegura;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;

public class AdminActivity extends AppCompatActivity {
    private TextView welcome;
    private TextView status;
    private View retry;
    private View actions;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!InterfaceNavigation.exigir(this, InterfazUsuario.ADMINISTRADOR)) return;
        setContentView(R.layout.activity_admin);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.adminRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        welcome = findViewById(R.id.adminWelcome);
        status = findViewById(R.id.adminStatus);
        retry = findViewById(R.id.adminRetry);
        retry.setOnClickListener(view -> checkAccess());
        actions = findViewById(R.id.adminActions);
        findViewById(R.id.adminProfile).setOnClickListener(view -> showProfileActions());
        findViewById(R.id.adminVerify).setOnClickListener(
                view -> openCommunityPage(CommunityActivity.ADMIN_VERIFICATION));
        findViewById(R.id.adminModerate).setOnClickListener(
                view -> openCommunityPage(CommunityActivity.ADMIN_MODERATION));
        checkAccess();
    }

    private void openCommunityPage(String page) {
        startActivity(new Intent(this, CommunityActivity.class).putExtra("page", page));
    }

    private void showProfileActions() {
        String[] options = {
                getString(R.string.citizen_home_switch),
                getString(R.string.admin_guide),
                getString(R.string.home_logout)
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.civic_profile)
                .setItems(options, (dialog, selected) -> {
                    if (selected == 0) {
                        InterfaceNavigation.selector(this);
                    } else if (selected == 1) {
                        GuiaUsoActivity.abrir(this, InterfazUsuario.ADMINISTRADOR.rol);
                    } else {
                        logout();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void checkAccess() {
        String token = SessionStore.load(this);
        if (token == null) {
            openLogin();
            return;
        }
        status.setVisibility(View.VISIBLE);
        status.setText(R.string.home_checking);
        actions.setVisibility(View.GONE);
        retry.setVisibility(View.GONE);
        new Thread(() -> {
            AuthApi.Profile profile;
            int access = 0;
            try {
                profile = AuthApi.profile(getString(R.string.api_base_url), token);
                if (profile.status == 200 && profile.hasRole("ADMINISTRADOR")) {
                    SessionStore.remember(this,profile);
                    access = AuthApi.adminAccess(getString(R.string.api_base_url), token);
                }
            } catch (IOException exception) {
                profile = new AuthApi.Profile(0, null, null);
            }
            AuthApi.Profile result = profile;
            int accessResult = access;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (result.status == 200 && accessResult == 200) {
                    welcome.setText(getString(R.string.admin_welcome, result.name));
                    status.setText(R.string.admin_authorized);
                    status.setVisibility(View.GONE);
                    actions.setVisibility(View.VISIBLE);
                } else if (result.status == 401 || result.status == 403
                        || (result.status == 200 && (accessResult == 401 || accessResult == 403
                        || !result.hasRole("ADMINISTRADOR")))) {
                    if(result.status==401||accessResult==401){SessionStore.clear(this);openLogin();}
                    else InterfaceNavigation.selector(this);
                } else {
                    status.setText(R.string.admin_error);
                    retry.setVisibility(View.VISIBLE);
                }
            });
        }).start();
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
