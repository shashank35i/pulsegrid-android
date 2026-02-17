package com.pulsegrid.app;

import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;


public class AdminActivity extends AppCompatActivity {

    private LinearLayout navHome, navInfo, navProfile;

    private FrameLayout frameHome, frameInfo, frameProfile;

    private ImageView iconHome, iconInfo, iconProfile;

    private TextView textHome, textInfo, textProfile;

    private int teal;
    private int gray;

    private enum Tab { HOME, INFO, PROFILE }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_main);

        teal = ContextCompat.getColor(this, R.color.teal_600);
        gray = ContextCompat.getColor(this, R.color.gray_light);

        navHome = findViewById(R.id.nav_home);
        navInfo = findViewById(R.id.nav_info);
        navProfile = findViewById(R.id.nav_profile);

        frameHome = findViewById(R.id.frame_home);
        frameInfo = findViewById(R.id.frame_info);
        frameProfile = findViewById(R.id.frame_profile);

        iconHome = findViewById(R.id.icon_home);
        iconInfo = findViewById(R.id.icon_info);
        iconProfile = findViewById(R.id.icon_profile);

        textHome = findViewById(R.id.text_home);
        textInfo = findViewById(R.id.text_info);
        textProfile = findViewById(R.id.text_profile);

        // Default tab
        selectTab(Tab.HOME);

        navHome.setOnClickListener(v -> selectTab(Tab.HOME));
        navInfo.setOnClickListener(v -> selectTab(Tab.INFO));
        navProfile.setOnClickListener(v -> selectTab(Tab.PROFILE));
    }

    private void selectTab(Tab tab) {
        // reset all
        frameHome.setBackground(null);
        frameInfo.setBackground(null);
        frameProfile.setBackground(null);

        iconHome.setColorFilter(gray);
        iconInfo.setColorFilter(gray);
        iconProfile.setColorFilter(gray);

        textHome.setTextColor(gray);
        textInfo.setTextColor(gray);
        textProfile.setTextColor(gray);

        // select
        if (tab == Tab.HOME) {
            frameHome.setBackgroundResource(R.drawable.bottom_nav_selected_bg_dark);
            iconHome.setColorFilter(teal);
            textHome.setTextColor(teal);
            showFragment(new AdminHomeFragment());
        } else if (tab == Tab.INFO) {
            frameInfo.setBackgroundResource(R.drawable.bottom_nav_selected_bg_dark);
            iconInfo.setColorFilter(teal);
            textInfo.setTextColor(teal);
            showFragment(new AdminInfoFragment());
        } else {
            frameProfile.setBackgroundResource(R.drawable.bottom_nav_selected_bg_dark);
            iconProfile.setColorFilter(teal);
            textProfile.setTextColor(teal);
            showFragment(new AdminProfileFragment());
        }
    }

    private void showFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .commit();
    }
}
