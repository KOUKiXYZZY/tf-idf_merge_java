package jedit.symbols;

import jedit.Compat;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * ソースに書かれた型名を、完全修飾名に直す。
 *
 * 探す順序: 囲んでいる型とその親の入れ子型 → 単一 import → 同じパッケージ →
 * ワイルドカード import → java.lang。見つからなければ null。
 */
public final class TypeNames {
    private final SymbolDb db;
    private final FileContext file;
    private final Map<String, Optional<String>> cache = new HashMap<>();

    public TypeNames(SymbolDb db, FileContext file) {
        this.db = db;
        this.file = file;
    }

    /**
     * @param name      書かれたままの名前（List、Map.Entry、java.util.List など）
     * @param enclosing 囲んでいる型の完全修飾名（内側から順）
     */
    public String resolve(String name, List<String> enclosing) {
        String key = name + "@" + (enclosing.isEmpty() ? "" : enclosing.get(0));
        Optional<String> cached = cache.get(key);
        if (cached == null) {
            cached = Optional.ofNullable(resolveUncached(name, enclosing));
            cache.put(key, cached);
        }
        return cached.orElse(null);
    }

    private String resolveUncached(String name, List<String> enclosing) {
        String[] parts = name.split("\\.");
        String base = resolveSimple(parts[0], enclosing);
        int next = 1;
        if (base == null) {
            // 完全修飾名として読む: 型になる最短の接頭辞を探す
            StringBuilder prefix = new StringBuilder(parts[0]);
            for (int i = 1; i < parts.length && base == null; i++) {
                prefix.append('.').append(parts[i]);
                if (db.type(prefix.toString()) != null) {
                    base = prefix.toString();
                    next = i + 1;
                }
            }
            if (base == null) {
                return null;
            }
        }
        for (int i = next; i < parts.length; i++) {
            String member = memberType(base, parts[i]);
            if (member == null) {
                if (db.type(base) != null) {
                    return null;
                }
                member = base + "." + parts[i]; // 表にない型の入れ子型: 名前をつないだものとみなす
            }
            base = member;
        }
        return base;
    }

    private String resolveSimple(String name, List<String> enclosing) {
        for (String type : enclosing) {
            if (type.equals(name) || type.endsWith("." + name)) {
                return type;
            }
            String member = memberType(type, name);
            if (member != null) {
                return member;
            }
        }
        String single = file.singleImports().get(name);
        if (single != null) {
            return single; // 表にない型でも、import が名前を決めている
        }
        for (String type : file.staticSingleImports().getOrDefault(name, Compat.listOf())) {
            String member = memberType(type, name);
            if (member != null) {
                return member;
            }
        }
        String samePackage = file.packageName().isEmpty() ? name : file.packageName() + "." + name;
        if (db.type(samePackage) != null) {
            return samePackage;
        }
        for (String prefix : file.onDemandImports()) {
            if (db.type(prefix + "." + name) != null) {
                return prefix + "." + name;
            }
            String member = memberType(prefix, name);
            if (member != null) {
                return member;
            }
        }
        for (String type : file.staticOnDemandImports()) {
            String member = memberType(type, name);
            if (member != null) {
                return member;
            }
        }
        if (db.type("java.lang." + name) != null) {
            return "java.lang." + name;
        }
        return null;
    }

    /** 型 owner、またはその親が持つ入れ子型 name の完全修飾名。 */
    private String memberType(String owner, String name) {
        Deque<String> queue = new ArrayDeque<>(Compat.listOf(owner));
        Set<String> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            String type = queue.removeFirst();
            if (!seen.add(type)) {
                continue;
            }
            if (db.type(type + "." + name) != null) {
                return type + "." + name;
            }
            for (TypeRelation relation : db.relations(type)) {
                String parent = relation.parentType();
                int lt = parent.indexOf('<');
                queue.addLast(lt < 0 ? parent : parent.substring(0, lt));
            }
        }
        return null;
    }
}
