package com.sip.backend.dto;

/** The installation UUID is local; the backend owns the public node identity. */
public class NodeEnrollmentRequest {
    private String installationId;
    public String getInstallationId() { return installationId; }
    public void setInstallationId(String installationId) { this.installationId = installationId; }
}
