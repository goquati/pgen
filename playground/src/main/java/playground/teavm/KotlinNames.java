package playground.teavm;

import java.util.HashMap;
import java.util.Map;

/**
 * Kotlin's names of JVM classes, as kotlin.jvm.internal.ClassReference returns them on the JVM. TeaVM's KotlinHacks
 * leave out this table, so that e.g. {@code Any::class.qualifiedName} is "java.lang.Object" instead of "kotlin.Any",
 * which breaks KotlinPoet ({@code Any::class.asTypeName()}).
 */
public final class KotlinNames {
    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        String[][] pairs = {
                {"java.lang.Object", "kotlin.Any"},
                {"java.lang.String", "kotlin.String"},
                {"java.lang.CharSequence", "kotlin.CharSequence"},
                {"java.lang.Throwable", "kotlin.Throwable"},
                {"java.lang.Cloneable", "kotlin.Cloneable"},
                {"java.lang.Number", "kotlin.Number"},
                {"java.lang.Comparable", "kotlin.Comparable"},
                {"java.lang.Enum", "kotlin.Enum"},
                {"java.lang.annotation.Annotation", "kotlin.Annotation"},
                {"java.lang.Iterable", "kotlin.collections.Iterable"},
                {"java.util.Iterator", "kotlin.collections.Iterator"},
                {"java.util.Collection", "kotlin.collections.Collection"},
                {"java.util.List", "kotlin.collections.List"},
                {"java.util.Set", "kotlin.collections.Set"},
                {"java.util.ListIterator", "kotlin.collections.ListIterator"},
                {"java.util.Map", "kotlin.collections.Map"},
                {"java.util.Map$Entry", "kotlin.collections.Map.Entry"},
                {"boolean", "kotlin.Boolean"}, {"java.lang.Boolean", "kotlin.Boolean"},
                {"char", "kotlin.Char"}, {"java.lang.Character", "kotlin.Char"},
                {"byte", "kotlin.Byte"}, {"java.lang.Byte", "kotlin.Byte"},
                {"short", "kotlin.Short"}, {"java.lang.Short", "kotlin.Short"},
                {"int", "kotlin.Int"}, {"java.lang.Integer", "kotlin.Int"},
                {"float", "kotlin.Float"}, {"java.lang.Float", "kotlin.Float"},
                {"long", "kotlin.Long"}, {"java.lang.Long", "kotlin.Long"},
                {"double", "kotlin.Double"}, {"java.lang.Double", "kotlin.Double"},
        };
        for (String[] pair : pairs) {
            NAMES.put(pair[0], pair[1]);
        }
    }

    private KotlinNames() {
    }

    public static String qualifiedName(Class<?> cls) {
        if (cls.isArray()) {
            // primitive arrays are Kotlin's own classes, e.g. ByteArray::class for byte[]
            Class<?> component = cls.getComponentType();
            if (component.isPrimitive()) {
                String name = component.getName();
                return "kotlin." + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Array";
            }
            return "kotlin.Array";
        }
        String name = cls.getName();
        String mapped = NAMES.get(name);
        return mapped != null ? mapped : name.replace('$', '.');
    }
}
