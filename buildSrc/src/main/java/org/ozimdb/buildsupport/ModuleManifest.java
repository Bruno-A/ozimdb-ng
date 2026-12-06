package org.ozimdb.buildsupport;

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Builds a deterministic manifest from every compiled named-module descriptor. */
public final class ModuleManifest {

    public static final int SCHEMA_VERSION = 1;

    private ModuleManifest() {
    }

    public static Map<String, Object> create(Set<Path> moduleJars) throws IOException {
        if (moduleJars.isEmpty()) {
            throw new IllegalArgumentException("At least one module jar is required");
        }
        for (Path moduleJar : moduleJars) {
            if (!Files.isRegularFile(moduleJar)) {
                throw new IllegalArgumentException("Module jar is missing: " + moduleJar);
            }
        }

        List<Path> jars = moduleJars.stream().sorted().toList();
        Set<ModuleReference> references = ModuleFinder.of(jars.toArray(Path[]::new)).findAll();
        if (references.size() != jars.size()) {
            throw new IllegalArgumentException("Expected " + jars.size() + " distinct named modules but found "
                    + references.size());
        }

        List<Map<String, Object>> modules = references.stream()
                .map(ModuleManifest::describeModule)
                .sorted(Comparator.comparing(module -> JsonSupport.string(module.get("name"), "module name")))
                .toList();
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", SCHEMA_VERSION);
        manifest.put("modules", modules);
        return manifest;
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("Usage: ModuleManifest <output.json> <module.jar> [<module.jar> ...]");
            System.exit(2);
            return;
        }
        Set<Path> jars = new TreeSet<>();
        for (int index = 1; index < args.length; index++) {
            jars.add(Path.of(args[index]));
        }
        JsonSupport.writeFile(Path.of(args[0]), create(jars));
    }

    private static Map<String, Object> describeModule(ModuleReference reference) {
        ModuleDescriptor descriptor = reference.descriptor();
        Map<String, Object> module = new LinkedHashMap<>();
        module.put("name", descriptor.name());
        module.put("automatic", descriptor.isAutomatic());
        module.put("open", descriptor.isOpen());

        List<Map<String, Object>> requires = descriptor.requires().stream()
                .sorted(Comparator.comparing(ModuleDescriptor.Requires::name))
                .map(requirement -> Map.of(
                        "name", requirement.name(),
                        "modifiers", requirement.modifiers().stream()
                                .map(modifier -> modifier.toString().toLowerCase(Locale.ROOT))
                                .sorted()
                                .toList()))
                .toList();
        module.put("requires", requires);

        List<Map<String, Object>> exports = descriptor.exports().stream()
                .sorted(Comparator.comparing(ModuleDescriptor.Exports::source))
                .map(export -> Map.of(
                        "source", export.source(),
                        "targets", export.targets().stream().sorted().toList()))
                .toList();
        module.put("exports", exports);

        List<Map<String, Object>> opens = descriptor.opens().stream()
                .sorted(Comparator.comparing(ModuleDescriptor.Opens::source))
                .map(open -> Map.of(
                        "source", open.source(),
                        "targets", open.targets().stream().sorted().toList()))
                .toList();
        module.put("opens", opens);
        module.put("uses", descriptor.uses().stream().sorted().toList());
        module.put("provides", descriptor.provides().stream()
                .sorted(Comparator.comparing(ModuleDescriptor.Provides::service))
                .map(provider -> Map.of(
                        "service", provider.service(),
                        "providers", provider.providers().stream().sorted().toList()))
                .toList());
        module.put("packages", descriptor.packages().stream().sorted().toList());
        descriptor.mainClass().ifPresent(mainClass -> module.put("mainClass", mainClass));
        return module;
    }
}
