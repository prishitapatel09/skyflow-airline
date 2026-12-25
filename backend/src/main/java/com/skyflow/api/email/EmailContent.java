package com.skyflow.api.email;

/** One email: a plain-text version for simple mail apps, and an HTML version for the rest. */
public record EmailContent(String subject, String text, String html) {
}
