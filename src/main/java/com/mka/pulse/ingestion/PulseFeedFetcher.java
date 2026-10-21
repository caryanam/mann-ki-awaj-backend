package com.mka.pulse.ingestion;

public interface PulseFeedFetcher {

    String fetchFeedContent(String feedUrl);
}
