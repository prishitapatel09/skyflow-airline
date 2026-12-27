package com.skyflow.api.election;

/** The one question background jobs ask before they work: "is it my turn?" */
public interface Leadership {

    boolean isLeader();
}
