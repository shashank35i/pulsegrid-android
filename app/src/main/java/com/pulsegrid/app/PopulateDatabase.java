package com.pulsegrid.app;

import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

public class PopulateDatabase extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_populate_database);

        DatabaseReference root = FirebaseDatabase.getInstance().getReference("users");

        // ---------------------------
        // Admin (USERNAME == PASSWORD, all UPPERCASE)
        // ---------------------------
        User admin1 = new User(
                "ADM001",                 // userId
                "ADM001",                 // password
                "Admin",                  // name
                "Admin",                  // role
                "Administration",         // department
                "admin@saveetha.com",     // email
                "+91 90000 00000",        // phone
                "Main Office",            // location
                null,                     // shift
                null,                     // supervisor
                "ic_admin_profile"        // profileImage (drawable name/string as you use)
        );

        root.child("admins").child("ADM001").setValue(admin1)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(this, "Admin added: ADM001 / ADM001", Toast.LENGTH_LONG).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    finish();
                });
    }
}
