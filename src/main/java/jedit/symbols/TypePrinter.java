package jedit.symbols;

import java.util.ArrayList;
import java.util.List;

import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.UnionType;
import javax.lang.model.type.WildcardType;

/**
 * javac の型（TypeMirror）を、シンボル表の書式の文字列にする。
 * 書式: java.util.Map<K, V>、int[]、? extends java.lang.Number、入れ子は java.util.Map.Entry。
 */
public final class TypePrinter {
    private TypePrinter() {
    }

    public static String print(TypeMirror type) {
        switch (type.getKind()) {
            case BOOLEAN:
            case BYTE:
            case SHORT:
            case INT:
            case LONG:
            case CHAR:
            case FLOAT:
            case DOUBLE:
            case VOID:
            case NULL:
                return type.getKind().name().toLowerCase();
            case NONE:
                return null;
            case ARRAY:
                return print(((ArrayType) type).getComponentType()) + "[]";
            case DECLARED:
            case ERROR: {
                DeclaredType declared = (DeclaredType) type;
                String name = declared.asElement() instanceof TypeElement
                        ? ((TypeElement) declared.asElement()).getQualifiedName().toString()
                        : declared.asElement().getSimpleName().toString();
                if (declared.getTypeArguments().isEmpty()) {
                    return name;
                }
                List<String> args = new ArrayList<>();
                for (TypeMirror arg : declared.getTypeArguments()) {
                    args.add(print(arg));
                }
                return name + "<" + String.join(", ", args) + ">";
            }
            case TYPEVAR: {
                TypeVariable variable = (TypeVariable) type;
                String name = variable.asElement().getSimpleName().toString();
                if (name.startsWith("capture") || name.startsWith("<") || name.isEmpty() || name.contains("#")) {
                    // キャプチャされた型変数は、上限で代表させる
                    return print(variable.getUpperBound());
                }
                return name;
            }
            case WILDCARD: {
                WildcardType wildcard = (WildcardType) type;
                if (wildcard.getExtendsBound() != null) {
                    return "? extends " + print(wildcard.getExtendsBound());
                }
                if (wildcard.getSuperBound() != null) {
                    return "? super " + print(wildcard.getSuperBound());
                }
                return "?";
            }
            case INTERSECTION: {
                List<String> bounds = new ArrayList<>();
                for (TypeMirror bound : ((IntersectionType) type).getBounds()) {
                    bounds.add(print(bound));
                }
                return String.join(" & ", bounds);
            }
            case UNION: {
                List<String> alternatives = new ArrayList<>();
                for (TypeMirror alternative : ((UnionType) type).getAlternatives()) {
                    alternatives.add(print(alternative));
                }
                return String.join(" | ", alternatives);
            }
            default:
                return type.toString();
        }
    }

    /** 型引数の宣言を "T" または "T extends A & B" の形にする。 */
    public static String printTypeParameter(TypeParameterElement parameter) {
        String name = parameter.getSimpleName().toString();
        List<String> bounds = new ArrayList<>();
        for (TypeMirror bound : parameter.getBounds()) {
            if (bound.getKind() == TypeKind.INTERSECTION) {
                for (TypeMirror part : ((IntersectionType) bound).getBounds()) {
                    bounds.add(print(part));
                }
            } else {
                bounds.add(print(bound));
            }
        }
        if (bounds.isEmpty() || (bounds.size() == 1 && bounds.get(0).equals("java.lang.Object"))) {
            return name;
        }
        return name + " extends " + String.join(" & ", bounds);
    }
}
