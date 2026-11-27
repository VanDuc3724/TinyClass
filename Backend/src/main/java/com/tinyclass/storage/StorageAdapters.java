package com.tinyclass.storage;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class StorageAdapters {
    private final Map<String, StorageAdapter> providers;

    public StorageAdapters(List<StorageAdapter> adapters) {
        providers = adapters.stream().collect(Collectors.toUnmodifiableMap(StorageAdapter::provider, Function.identity()));
    }

    public StorageAdapter require(String provider) {
        var adapter = providers.get(provider);
        if (adapter == null) throw new IllegalStateException("Unsupported storage provider: " + provider);
        return adapter;
    }
}
