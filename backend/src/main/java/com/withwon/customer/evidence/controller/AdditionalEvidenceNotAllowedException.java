package com.withwon.customer.evidence.controller;

public class AdditionalEvidenceNotAllowedException extends RuntimeException {

    public AdditionalEvidenceNotAllowedException() {
        super("Additional evidence can only be uploaded to an open submitted incident.");
    }
}
