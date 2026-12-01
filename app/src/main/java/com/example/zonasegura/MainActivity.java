package com.example.zonasegura;

import android.os.Bundle;
import android.content.Intent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import java.io.IOException;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class MainActivity extends AppCompatActivity {
    private TextInputLayout emailLayout;
    private TextInputLayout passwordLayout;
    private TextInputEditText emailInput;
    private TextInputEditText passwordInput;
    private TextView loginStatus;
    private MaterialButton loginButton;
    private MaterialButton signInTab;
    private MaterialButton registerTab;
    private TextInputLayout nameLayout;
    private TextInputEditText nameInput;
    private boolean registering;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean preview = BuildConfig.OFFLINE_DEMO;
        String savedToken = SessionStore.load(this);
        if (preview && savedToken != null && InterfazUsuario.CIUDADANO.rol.equals(SessionStore.selectedRole(this))) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
            return;
        }
        if (!preview && savedToken != null) {
            startActivity(new Intent(this, InterfacesActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        emailLayout = findViewById(R.id.emailLayout);
        passwordLayout = findViewById(R.id.passwordLayout);
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginStatus = findViewById(R.id.loginStatus);
        loginButton = findViewById(R.id.loginButton);

        signInTab = findViewById(R.id.signInTab);
        registerTab = findViewById(R.id.registerAccount);
        nameLayout = findViewById(R.id.authInlineNameLayout);
        nameInput = findViewById(R.id.authInlineName);
        signInTab.setOnClickListener(v -> selectForm(false));
        registerTab.setOnClickListener(v -> selectForm(true));
        findViewById(R.id.recoverAccount).setOnClickListener(v ->
                startActivity(new Intent(this, CommunityActivity.class).putExtra("page", "Recuperar contraseña")));
        loginButton.setOnClickListener(view -> {
            if (registering) submitRegistration();
            else if (preview) openPreview();
            else submitLogin();
        });
        showForm(savedInstanceState != null && savedInstanceState.getBoolean("registering"));
        passwordInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                if (loginButton.isEnabled()) loginButton.performClick();
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("registering", registering);
    }

    private void selectForm(boolean registration) {
        if (registering == registration || !loginButton.isEnabled()) return;
        passwordInput.setText("");
        showForm(registration);
    }

    private void showForm(boolean registration) {
        registering = registration;
        signInTab.setSelected(!registration);
        registerTab.setSelected(registration);
        findViewById(R.id.authInlineNameSection).setVisibility(registration ? View.VISIBLE : View.GONE);
        findViewById(R.id.recoverAccount).setVisibility(registration ? View.GONE : View.VISIBLE);
        findViewById(R.id.authRegistrationSpacing).setVisibility(registration ? View.VISIBLE : View.GONE);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            passwordInput.setAutofillHints(registration ? "newPassword" : "password");
        }
        if (registration) loginButton.setText(R.string.account_create);
        else if (BuildConfig.OFFLINE_DEMO) loginButton.setText("Ver interfaz ciudadana");
        else loginButton.setText(R.string.login_action);
        nameLayout.setError(null);
        emailLayout.setError(null);
        passwordLayout.setError(null);
        loginStatus.setVisibility(View.GONE);
    }

    private void openPreview() {
        try {
            SessionStore.save(this, "vista-local", getString(R.string.citizen_profile_sample_email));
            AuthApi.Profile profile = AuthApi.profile(getString(R.string.api_base_url), "vista-local");
            SessionStore.remember(this, profile);
            InterfaceNavigation.elegir(this, InterfazUsuario.CIUDADANO);
        } catch (Exception error) {
            loginStatus.setVisibility(View.VISIBLE);
            loginStatus.setText("No se pudo abrir la vista local.");
        }
    }

    private void submitRegistration() {
        String name = nameInput.getText().toString().trim();
        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();
        nameLayout.setError(null);
        emailLayout.setError(null);
        passwordLayout.setError(null);
        loginStatus.setVisibility(View.GONE);
        if (name.isEmpty()) {
            nameLayout.setError(getString(R.string.auth_name_required));
            nameInput.requestFocus();
            return;
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailLayout.setError(getString(R.string.login_email_invalid));
            emailInput.requestFocus();
            return;
        }
        if (password.length() < 8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            passwordLayout.setError(getString(R.string.auth_password_limits));
            passwordInput.requestFocus();
            return;
        }
        loginStatus.setVisibility(View.VISIBLE);
        if (BuildConfig.OFFLINE_DEMO) {
            loginStatus.setText(R.string.auth_account_preview);
            return;
        }
        setAuthBusy(true);
        loginStatus.setText(R.string.auth_registration_loading);
        new Thread(() -> {
            boolean created;
            try {
                org.json.JSONObject data = new org.json.JSONObject()
                        .put("nombre", name).put("correo", email).put("password", password);
                CommunityApi.call(this, true, "/api/auth/register", data, null);
                created = true;
            } catch (Exception error) {
                created = false;
            }
            boolean success = created;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                setAuthBusy(false);
                if (success) {
                    nameInput.setText("");
                    selectForm(false);
                    emailInput.setText(email);
                }
                loginStatus.setText(success ? R.string.auth_registration_success : R.string.auth_registration_error);
                loginStatus.setVisibility(View.VISIBLE);
            });
        }).start();
    }

    private void setAuthBusy(boolean busy) {
        loginButton.setEnabled(!busy);
        signInTab.setEnabled(!busy);
        registerTab.setEnabled(!busy);
    }

    private void submitLogin() {
        String email = emailInput.getText() == null ? "" : emailInput.getText().toString().trim();
        String password = passwordInput.getText() == null ? "" : passwordInput.getText().toString();
        LoginValidator.Result result = LoginValidator.validate(email, password);

        emailLayout.setError(null);
        passwordLayout.setError(null);
        loginStatus.setVisibility(View.GONE);

        if (result.emailError != LoginValidator.EmailError.NONE) {
            emailLayout.setError(getString(result.emailError == LoginValidator.EmailError.EMPTY
                    ? R.string.login_email_required : R.string.login_email_invalid));
        }
        if (result.passwordMissing) {
            passwordLayout.setError(getString(R.string.login_password_required));
        }
        if (!result.isValid()) {
            if (result.emailError != LoginValidator.EmailError.NONE) {
                emailInput.requestFocus();
            } else {
                passwordInput.requestFocus();
            }
            return;
        }

        setAuthBusy(true);
        loginStatus.setText(R.string.login_loading);
        loginStatus.setVisibility(View.VISIBLE);
        new Thread(() -> {
            AuthApi.Result response;
            try {
                response = AuthApi.login(getString(R.string.api_base_url), email, password);
            } catch (IOException exception) {
                response = new AuthApi.Result(0, null, null);
            }
            AuthApi.Result outcome = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                setAuthBusy(false);
                if (outcome.status == 200) {
                    try {
                        SessionStore.save(this, outcome.token, email);
                        passwordInput.setText("");
                        startActivity(new Intent(this, InterfacesActivity.class));
                        finish();
                    } catch (Exception exception) {
                        loginStatus.setText(R.string.login_session_error);
                    }
                } else if (outcome.status == 401) {
                    loginStatus.setText(R.string.login_invalid_credentials);
                } else if (outcome.status == -1) {
                    loginStatus.setText(R.string.login_backend_pending);
                } else if (outcome.status == 0) {
                    loginStatus.setText(R.string.login_connection_error);
                } else {
                    loginStatus.setText(R.string.login_server_error);
                }
            });
        }).start();
    }
}
