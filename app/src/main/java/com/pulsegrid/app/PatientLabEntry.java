package com.pulsegrid.app;

import java.util.HashMap;
import java.util.Map;

public class PatientLabEntry {
    public String category;
    public String timestamp;
    public long timestampMs;
    public String doctorId;
    public String labTechnicianId;
    public Map<String, String> results = new HashMap<>();
    public Map<String, String> units = new HashMap<>();
    public Map<String, Boolean> criticalFlags = new HashMap<>();
    public java.util.List<Map<String, Object>> resultsList = new java.util.ArrayList<>();
}
