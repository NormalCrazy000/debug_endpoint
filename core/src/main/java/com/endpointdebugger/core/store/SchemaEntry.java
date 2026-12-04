package com.endpointdebugger.core.store;

/** A schema library entry; stores the path, not a copy of the schema. */
public record SchemaEntry(String name, String format, String path) {}
