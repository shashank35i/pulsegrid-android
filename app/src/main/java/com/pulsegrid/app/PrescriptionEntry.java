package com.pulsegrid.app;

import java.util.ArrayList;
import java.util.List;

public class PrescriptionEntry {
    public String prescriptionId;
    public String patientId;
    public String patientName;
    public String doctorId;
    public String doctorName;
    public String doctorSpecialty;
    public String clinicLine;
    public String registrationNo;
    public String dateLabel;
    public long timestampMs;
    public String diagnosis;
    public String notes;
    public String signatureName;
    public List<MedicineItem> medicines = new ArrayList<>();

    public static class MedicineItem {
        public String name;
        public String instruction;

        public MedicineItem() {}

        public MedicineItem(String name, String instruction) {
            this.name = name;
            this.instruction = instruction;
        }
    }
}
