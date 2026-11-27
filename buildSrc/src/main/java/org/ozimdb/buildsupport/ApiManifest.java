package org.ozimdb.buildsupport;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Builds a deterministic, path-independent manifest from the compiled public API. */
public final class ApiManifest {

    public static final String ARTIFACT = "ozimdb-api";
    public static final int SCHEMA_VERSION = 1;

    private static final List<String> PUBLIC_PACKAGES = List.of(
            "org.ozim.db.api",
            "org.ozim.db.api.adapter",
            "org.ozim.db.api.config",
            "org.ozim.db.api.exception",
            "org.ozim.db.api.history",
            "org.ozim.db.api.index",
            "org.ozim.db.api.integrity",
            "org.ozim.db.api.query",
            "org.ozim.db.api.schema");

    private static final List<String> MODIFIER_NAMES = List.of(
            "abstract", "final", "native", "private", "protected", "public",
            "static", "strictfp", "synchronized", "transient", "volatile");

    private ApiManifest() {
    }

    public static Map<String, Object> create(Path apiJar) throws IOException {
        if (!Files.isRegularFile(apiJar)) {
            throw new IllegalArgumentException("API jar is missing: " + apiJar);
        }

        List<String> classNames = new ArrayList<>();
        try (JarFile jar = new JarFile(apiJar.toFile())) {
            for (JarEntry entry : jar.stream().toList()) {
                String name = entry.getName();
                if (entry.isDirectory() || !name.endsWith(".class") || name.startsWith("META-INF/")) {
                    continue;
                }
                String className = name.substring(0, name.length() - ".class".length()).replace('/', '.');
                if (!className.equals("module-info") && !className.endsWith(".package-info")) {
                    classNames.add(className);
                }
            }
        }
        classNames.sort(Comparator.naturalOrder());

        List<Map<String, Object>> types = new ArrayList<>();
        Set<String> packages = new TreeSet<>();
        URL jarUrl = apiJar.toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[] {jarUrl}, ClassLoader.getPlatformClassLoader())) {
            for (String className : classNames) {
                String packageName = packageName(className);
                if (!PUBLIC_PACKAGES.contains(packageName)) {
                    continue;
                }
                Class<?> type;
                try {
                    type = Class.forName(className, false, loader);
                } catch (ClassNotFoundException | LinkageError exception) {
                    throw new IllegalArgumentException("Cannot inspect API class " + className, exception);
                }
                if (!isPubliclyAccessible(type)) {
                    continue;
                }
                packages.add(packageName);
                types.add(describeType(type));
            }
        }

        Set<String> expectedPackages = new TreeSet<>(PUBLIC_PACKAGES);
        if (!packages.equals(expectedPackages)) {
            throw new IllegalArgumentException("Public API packages do not match the accepted contract: expected "
                    + expectedPackages + " but found " + packages);
        }
        types.sort(Comparator.comparing(type -> JsonSupport.string(type.get("name"), "type name")));

        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", SCHEMA_VERSION);
        manifest.put("artifact", ARTIFACT);
        manifest.put("packages", new ArrayList<>(packages));
        manifest.put("types", types);
        return manifest;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Usage: ApiManifest <ozimdb-api.jar> <output.json>");
            System.exit(2);
            return;
        }
        JsonSupport.writeFile(Path.of(args[1]), create(Path.of(args[0])));
    }

    private static Map<String, Object> describeType(Class<?> type) {
        Map<String, Object> description = new LinkedHashMap<>();
        description.put("name", type.getName());
        description.put("kind", kind(type));
        description.put("modifiers", modifiers(type.getModifiers()));

        Class<?> superclass = type.getSuperclass();
        if (superclass != null && superclass != Object.class) {
            description.put("superclass", genericName(type.getGenericSuperclass()));
        }
        description.put("interfaces", java.util.Arrays.stream(type.getGenericInterfaces())
                .map(ApiManifest::genericName)
                .sorted()
                .toList());
        description.put("typeParameters", typeParameters(type.getTypeParameters()));
        if (type.isSealed()) {
            description.put("permittedSubclasses", java.util.Arrays.stream(type.getPermittedSubclasses())
                    .map(Class::getName)
                    .sorted()
                    .toList());
        }
        if (type.isRecord()) {
            description.put("recordComponents", java.util.Arrays.stream(type.getRecordComponents())
                    .map(component -> Map.of(
                            "name", component.getName(),
                            "type", genericName(component.getGenericType())))
                    .toList());
        }
        if (type.isEnum()) {
            description.put("enumConstants", java.util.Arrays.stream(type.getEnumConstants())
                    .map(constant -> ((Enum<?>) constant).name())
                    .toList());
        }

        description.put("constructors", java.util.Arrays.stream(type.getDeclaredConstructors())
                .filter(constructor -> isApiMember(constructor.getModifiers()) && !constructor.isSynthetic())
                .map(ApiManifest::describeConstructor)
                .sorted(Comparator.comparing(member -> JsonSupport.string(member.get("descriptor"), "constructor descriptor")))
                .toList());
        description.put("fields", java.util.Arrays.stream(type.getDeclaredFields())
                .filter(field -> isApiMember(field.getModifiers()) && !field.isSynthetic() && !field.isEnumConstant())
                .map(ApiManifest::describeField)
                .sorted(Comparator.comparing(member -> JsonSupport.string(member.get("name"), "field name")))
                .toList());
        description.put("methods", java.util.Arrays.stream(type.getDeclaredMethods())
                .filter(method -> isApiMember(method.getModifiers())
                        && !method.isSynthetic()
                        && !method.isBridge())
                .map(ApiManifest::describeMethod)
                .sorted(Comparator.comparing(member -> methodKey(member)))
                .toList());
        return description;
    }

    private static Map<String, Object> describeConstructor(Constructor<?> constructor) {
        Map<String, Object> description = new LinkedHashMap<>();
        description.put("descriptor", descriptor(constructor));
        description.put("genericSignature", genericSignature(constructor));
        description.put("modifiers", modifiers(constructor.getModifiers()));
        description.put("typeParameters", typeParameters(constructor.getTypeParameters()));
        description.put("throws", thrownTypes(constructor));
        description.put("checkedThrows", checkedThrows(constructor));
        return description;
    }

    private static Map<String, Object> describeField(Field field) {
        Map<String, Object> description = new LinkedHashMap<>();
        description.put("name", field.getName());
        description.put("descriptor", descriptor(field.getType()));
        description.put("genericType", genericName(field.getGenericType()));
        description.put("modifiers", modifiers(field.getModifiers()));
        return description;
    }

    private static Map<String, Object> describeMethod(Method method) {
        Map<String, Object> description = new LinkedHashMap<>();
        description.put("name", method.getName());
        description.put("descriptor", descriptor(method));
        description.put("parameterDescriptor", parameterDescriptor(method.getParameterTypes()));
        description.put("genericSignature", genericSignature(method));
        description.put("modifiers", modifiers(method.getModifiers()));
        description.put("typeParameters", typeParameters(method.getTypeParameters()));
        description.put("throws", thrownTypes(method));
        description.put("checkedThrows", checkedThrows(method));
        return description;
    }

    private static List<Map<String, Object>> typeParameters(TypeVariable<?>[] variables) {
        return java.util.Arrays.stream(variables)
                .map(variable -> Map.of(
                        "name", variable.getName(),
                        "bounds", java.util.Arrays.stream(variable.getBounds())
                                .map(ApiManifest::genericName)
                                .sorted()
                                .toList()))
                .toList();
    }

    private static List<String> thrownTypes(Executable executable) {
        return java.util.Arrays.stream(executable.getGenericExceptionTypes())
                .map(ApiManifest::genericName)
                .sorted()
                .toList();
    }

    private static List<String> checkedThrows(Executable executable) {
        return java.util.Arrays.stream(executable.getExceptionTypes())
                .filter(ApiManifest::isCheckedException)
                .map(Class::getName)
                .sorted()
                .toList();
    }

    private static boolean isCheckedException(Class<?> type) {
        if (type == RuntimeException.class || type == Error.class) {
            return false;
        }
        Class<?> current = type;
        while (current != null) {
            if (current == RuntimeException.class || current == Error.class) {
                return false;
            }
            current = current.getSuperclass();
        }
        return true;
    }

    private static String genericSignature(Executable executable) {
        StringBuilder signature = new StringBuilder();
        if (executable.getTypeParameters().length > 0) {
            signature.append('<');
            for (TypeVariable<?> variable : executable.getTypeParameters()) {
                signature.append(variable.getName()).append(':');
                for (Type bound : variable.getBounds()) {
                    signature.append(genericName(bound));
                }
            }
            signature.append('>');
        }
        signature.append('(');
        for (Type parameter : executable.getGenericParameterTypes()) {
            signature.append(genericName(parameter));
        }
        signature.append(')');
        if (executable instanceof Method method) {
            signature.append(genericName(method.getGenericReturnType()));
        } else {
            signature.append("void");
        }
        return signature.toString();
    }

    private static String descriptor(Constructor<?> constructor) {
        return parameterDescriptor(constructor.getParameterTypes()) + "V";
    }

    private static String descriptor(Method method) {
        return parameterDescriptor(method.getParameterTypes()) + descriptor(method.getReturnType());
    }

    private static String parameterDescriptor(Class<?>[] parameters) {
        StringBuilder descriptor = new StringBuilder("(");
        for (Class<?> parameter : parameters) {
            descriptor.append(descriptor(parameter));
        }
        return descriptor.append(')').toString();
    }

    private static String descriptor(Class<?> type) {
        if (type == void.class) {
            return "V";
        }
        if (type == boolean.class) {
            return "Z";
        }
        if (type == byte.class) {
            return "B";
        }
        if (type == char.class) {
            return "C";
        }
        if (type == short.class) {
            return "S";
        }
        if (type == int.class) {
            return "I";
        }
        if (type == long.class) {
            return "J";
        }
        if (type == float.class) {
            return "F";
        }
        if (type == double.class) {
            return "D";
        }
        if (type.isArray()) {
            return "[" + descriptor(type.getComponentType());
        }
        return "L" + type.getName().replace('.', '/') + ";";
    }

    private static String genericName(Type type) {
        if (type instanceof Class<?> typeClass) {
            return typeClass.isArray()
                    ? genericName(typeClass.getComponentType()) + "[]"
                    : typeClass.getName();
        }
        if (type instanceof ParameterizedType parameterized) {
            StringBuilder name = new StringBuilder(genericName(parameterized.getRawType())).append('<');
            Type[] arguments = parameterized.getActualTypeArguments();
            for (int index = 0; index < arguments.length; index++) {
                if (index > 0) {
                    name.append(',');
                }
                name.append(genericName(arguments[index]));
            }
            return name.append('>').toString();
        }
        if (type instanceof GenericArrayType array) {
            return genericName(array.getGenericComponentType()) + "[]";
        }
        if (type instanceof TypeVariable<?> variable) {
            return variable.getName();
        }
        if (type instanceof WildcardType wildcard) {
            if (wildcard.getLowerBounds().length > 0) {
                return "? super " + genericName(wildcard.getLowerBounds()[0]);
            }
            if (wildcard.getUpperBounds().length > 0
                    && !(wildcard.getUpperBounds()[0] instanceof Class<?> upper && upper == Object.class)) {
                return "? extends " + genericName(wildcard.getUpperBounds()[0]);
            }
            return "?";
        }
        throw new IllegalArgumentException("Unsupported reflected type: " + type);
    }

    private static List<String> modifiers(int modifierBits) {
        List<String> result = new ArrayList<>();
        for (String name : MODIFIER_NAMES) {
            if (hasModifier(modifierBits, name)) {
                result.add(name);
            }
        }
        result.sort(String::compareTo);
        return result;
    }

    private static boolean hasModifier(int modifierBits, String name) {
        return switch (name) {
            case "abstract" -> Modifier.isAbstract(modifierBits);
            case "final" -> Modifier.isFinal(modifierBits);
            case "native" -> Modifier.isNative(modifierBits);
            case "private" -> Modifier.isPrivate(modifierBits);
            case "protected" -> Modifier.isProtected(modifierBits);
            case "public" -> Modifier.isPublic(modifierBits);
            case "static" -> Modifier.isStatic(modifierBits);
            case "strictfp" -> Modifier.isStrict(modifierBits);
            case "synchronized" -> Modifier.isSynchronized(modifierBits);
            case "transient" -> Modifier.isTransient(modifierBits);
            case "volatile" -> Modifier.isVolatile(modifierBits);
            default -> throw new IllegalArgumentException("Unknown modifier " + name);
        };
    }

    private static boolean isApiMember(int modifierBits) {
        return Modifier.isPublic(modifierBits) || Modifier.isProtected(modifierBits);
    }

    private static boolean isPubliclyAccessible(Class<?> type) {
        if (!Modifier.isPublic(type.getModifiers())
                || type.isSynthetic()
                || type.isAnonymousClass()
                || type.isLocalClass()
                || type.getEnclosingMethod() != null
                || type.getEnclosingConstructor() != null) {
            return false;
        }
        Class<?> enclosing = type.getEnclosingClass();
        return enclosing == null || isPubliclyAccessible(enclosing);
    }

    private static String kind(Class<?> type) {
        if (type.isAnnotation()) {
            return "annotation";
        }
        if (type.isEnum()) {
            return "enum";
        }
        if (type.isRecord()) {
            return "record";
        }
        return type.isInterface() ? "interface" : "class";
    }

    private static String packageName(String className) {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? "" : className.substring(0, dot);
    }

    private static String methodKey(Map<String, Object> method) {
        return JsonSupport.string(method.get("name"), "method name")
                + JsonSupport.string(method.get("parameterDescriptor"), "method parameter descriptor");
    }
}
