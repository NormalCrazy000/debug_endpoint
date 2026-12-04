package com.endpointdebugger.app.ui;

import com.endpointdebugger.core.decode.SchemaException;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Caches message type lists per (format, path, last-modified time); a changed file is looked up again. */
final class MessageTypeCache {

    /** The uncached lookup, for example {@code DecoderRegistry::messageTypes}. */
    interface Lookup {
        List<String> messageTypes(String format, String path) throws SchemaException;
    }

    private final Lookup lookup;
    private final Map<String, List<String>> cache = new ConcurrentHashMap<>();

    MessageTypeCache(Lookup lookup) {
        this.lookup = lookup;
    }

    /** The cached list if the file is unchanged since it was cached. */
    Optional<List<String>> peek(String format, String path) {
        return Optional.ofNullable(cache.get(key(format, path)));
    }

    /** Cached or computed; may be slow (starts protoc for .proto files), so call it off the FX thread. */
    List<String> get(String format, String path) throws SchemaException {
        String key = key(format, path);
        List<String> hit = cache.get(key);
        if (hit != null) {
            return hit;
        }
        List<String> types = List.copyOf(lookup.messageTypes(format, path));
        cache.put(key, types);
        return types;
    }

    private static String key(String format, String path) {
        return format + '|' + path + '|' + new File(path).lastModified();
    }
}
