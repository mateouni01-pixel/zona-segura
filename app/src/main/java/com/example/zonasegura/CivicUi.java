package com.example.zonasegura;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.view.ViewCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** Componentes visuales compartidos; cada rol conserva su color y sus permisos. */
final class CivicUi {
    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable surface(Context context, int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, 16));
        shape.setStroke(dp(context, 1), InterfaceAppearance.color(context, R.attr.civicColorCardBorder));
        return shape;
    }

    static LinearLayout card(LinearLayout parent) {
        Context context = parent.getContext();
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 12));
        card.setBackground(surface(context, InterfaceAppearance.color(context, com.google.android.material.R.attr.colorSurface)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 12);
        parent.addView(card, params);
        return card;
    }

    static TextView text(LinearLayout parent, String value, int size, boolean strong) {
        Context context = parent.getContext();
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(InterfaceAppearance.color(context, R.attr.civicColorText));
        text.setLineSpacing(dp(context, 3), 1f);
        if (strong) text.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(context, 8);
        parent.addView(text, params);
        return text;
    }

    static TextView heading(LinearLayout parent, String value) {
        TextView title = text(parent, value, 26, true);
        ViewCompat.setAccessibilityHeading(title, true);
        return title;
    }

    static MaterialButton button(LinearLayout parent, String value, boolean outlined, Runnable action) {
        Context context = parent.getContext();
        MaterialButton button = new MaterialButton(context, null, outlined
                ? com.google.android.material.R.attr.materialButtonOutlinedStyle
                : com.google.android.material.R.attr.materialButtonStyle);
        button.setText(value);
        button.setAllCaps(false);
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 6);
        parent.addView(button, params);
        return button;
    }

    static EditText field(LinearLayout parent, String hint, String value) {
        Context context = parent.getContext();
        TextInputLayout box = new TextInputLayout(context);
        box.setHint(hint);
        box.setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE);
        int radius = dp(context, 12);
        box.setBoxCornerRadii(radius, radius, radius, radius);
        box.setBoxBackgroundColor(InterfaceAppearance.color(context, com.google.android.material.R.attr.colorSurface));
        TextInputEditText input = new TextInputEditText(box.getContext());
        input.setId(View.generateViewId());
        input.setText(value);
        input.setTextSize(16);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        input.setPadding(dp(context, 12), dp(context, 14), dp(context, 12), dp(context, 14));
        box.addView(input, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, 10);
        params.bottomMargin = dp(context, 8);
        parent.addView(box, params);
        return input;
    }

    private CivicUi() {}
}
