package com.sip.backend.dto;

/** Binds a one-time provisioning token to one Pi installation UUID. */
public class NodeEnrollmentTokenRequest {
    private String installationId;
    public String getInstallationId() { return installationId; }
    public void setInstallationId(String installationId) { this.installationId = installationId; }
}
