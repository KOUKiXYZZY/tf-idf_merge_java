package jedit.symbols;

import jedit.Compat;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * SQLite に入れたシンボル表。JDK、jar、ソースの宣言（型、継承関係、メソッド、フィールド）を持つ。
 *
 * 使い方: open → indexJdk / indexJars / indexSources → type / methods / field などで検索。
 * 変わっていない JDK、jar、ソースファイルは読み直さない。
 */
public final class SymbolDb implements AutoCloseable {
    private static final String SEP = ";";

    private final Connection conn;
    private final Map<String, Optional<TypeInfo>> typeCache = new HashMap<>();
    private final Map<String, List<TypeRelation>> relationCache = new HashMap<>();
    private final Map<String, Map<String, List<MethodInfo>>> methodCache = new HashMap<>();
    private final Map<String, Map<String, FieldInfo>> fieldCache = new HashMap<>();

    private SymbolDb(Connection conn) {
        this.conn = conn;
    }

    /** シンボル表のファイルを開く。なければ作る。 */
    public static SymbolDb open(Path file) {
        try {
            Connection conn = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            SymbolDb db = new SymbolDb(conn);
            db.createSchema();
            return db;
        } catch (SQLException e) {
            throw new SymbolDbException("cannot open symbol table: " + file, e);
        }
    }

    private void createSchema() throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA synchronous = OFF");
            st.execute("CREATE TABLE IF NOT EXISTS types (\n"
                    + "    id INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                    + "    fqn TEXT NOT NULL UNIQUE,\n"
                    + "    package TEXT NOT NULL,\n"
                    + "    simple_name TEXT NOT NULL,\n"
                    + "    outer_fqn TEXT,\n"
                    + "    kind TEXT NOT NULL,\n"
                    + "    type_params TEXT NOT NULL,\n"
                    + "    access_modifier TEXT,\n"
                    + "    is_static INTEGER NOT NULL,\n"
                    + "    is_final INTEGER NOT NULL,\n"
                    + "    is_abstract INTEGER NOT NULL,\n"
                    + "    origin TEXT NOT NULL,\n"
                    + "    origin_path TEXT NOT NULL,\n"
                    + "    line INTEGER\n"
                    + ")");
            st.execute("CREATE TABLE IF NOT EXISTS type_relations (\n"
                    + "    id INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                    + "    type_id INTEGER NOT NULL,\n"
                    + "    relation TEXT NOT NULL,\n"
                    + "    parent_type TEXT NOT NULL\n"
                    + ")");
            st.execute("CREATE TABLE IF NOT EXISTS methods (\n"
                    + "    id INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                    + "    type_id INTEGER NOT NULL,\n"
                    + "    kind TEXT NOT NULL,\n"
                    + "    name TEXT NOT NULL,\n"
                    + "    param_count INTEGER NOT NULL,\n"
                    + "    param_types TEXT NOT NULL,\n"
                    + "    return_type TEXT,\n"
                    + "    type_params TEXT NOT NULL,\n"
                    + "    access_modifier TEXT,\n"
                    + "    is_static INTEGER NOT NULL,\n"
                    + "    is_abstract INTEGER NOT NULL,\n"
                    + "    is_varargs INTEGER NOT NULL,\n"
                    + "    line INTEGER\n"
                    + ")");
            st.execute("CREATE TABLE IF NOT EXISTS fields (\n"
                    + "    id INTEGER PRIMARY KEY AUTOINCREMENT,\n"
                    + "    type_id INTEGER NOT NULL,\n"
                    + "    kind TEXT NOT NULL,\n"
                    + "    name TEXT NOT NULL,\n"
                    + "    type TEXT,\n"
                    + "    access_modifier TEXT,\n"
                    + "    is_static INTEGER NOT NULL,\n"
                    + "    is_final INTEGER NOT NULL,\n"
                    + "    line INTEGER\n"
                    + ")");
            st.execute("CREATE TABLE IF NOT EXISTS sources (\n"
                    + "    origin_path TEXT PRIMARY KEY,\n"
                    + "    origin TEXT NOT NULL,\n"
                    + "    fingerprint TEXT NOT NULL,\n"
                    + "    indexed_at TEXT NOT NULL\n"
                    + ")");
            st.execute("CREATE INDEX IF NOT EXISTS idx_types_simple ON types(simple_name)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_types_package ON types(package)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_types_origin ON types(origin_path)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_relations_type ON type_relations(type_id)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_methods_type ON methods(type_id, name)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_fields_type ON fields(type_id, name)");
        }
    }

    // ---------------------------------------------------------------- 作成

    /** 動かしている JDK の全モジュールの宣言を入れる。同じ版が入っていれば何もしない。 */
    public void indexJdk() {
        ElementsIndexer.indexJdk(this);
    }

    /** jar の中の宣言を入れる。渡した jar 全体をクラスパスとして読む。 */
    public void indexJars(List<Path> jars) {
        ElementsIndexer.indexJars(this, jars);
    }

    /** フォルダの下の .java をすべて読んで宣言を入れる。JDK と jar を先に入れておくこと。 */
    public void indexSources(Path root) {
        SourceIndexer.indexPaths(this, Compat.listOf(root));
    }

    /**
     * 指定した .java（フォルダならその下の .java すべて）を読んで宣言を入れる。
     * ソースのフォルダが複数あるときは、1 回の呼び出しにまとめて渡すこと
     * （互いの型名を完全修飾名に直すため）。1 つでも変わっていれば、渡したものをすべて読み直す。
     */
    public void indexSources(List<Path> paths) {
        SourceIndexer.indexPaths(this, paths);
    }

    // ---------------------------------------------------------------- 検索

    /** 完全修飾名で型を引く。なければ null。 */
    public TypeInfo type(String fqn) {
        Optional<TypeInfo> cached = typeCache.get(fqn);
        if (cached == null) {
            cached = Optional.ofNullable(loadType(fqn));
            typeCache.put(fqn, cached);
        }
        return cached.orElse(null);
    }

    /** その型が直接宣言している継承関係。 */
    public List<TypeRelation> relations(String fqn) {
        return relationCache.computeIfAbsent(fqn, this::loadRelations);
    }

    /** その型が直接宣言している、指定した名前のメソッド。 */
    public List<MethodInfo> methods(String fqn, String name) {
        return methodsByName(fqn).getOrDefault(name, Compat.listOf());
    }

    /** その型が直接宣言しているメソッドすべて（コンストラクタを除く）。 */
    public List<MethodInfo> methods(String fqn) {
        List<MethodInfo> all = new ArrayList<>();
        methodsByName(fqn).forEach((name, list) -> {
            if (!name.equals("<init>")) {
                all.addAll(list);
            }
        });
        return all;
    }

    /** その型が直接宣言しているコンストラクタ。 */
    public List<MethodInfo> constructors(String fqn) {
        return methodsByName(fqn).getOrDefault("<init>", Compat.listOf());
    }

    /** その型が直接宣言している、指定した名前のフィールド。なければ null。 */
    public FieldInfo field(String fqn, String name) {
        return fieldCache.computeIfAbsent(fqn, this::loadFields).get(name);
    }

    /** 種類ごとの件数。 */
    public Map<String, Long> stats() {
        Map<String, Long> result = new LinkedHashMap<>();
        try (Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT origin, COUNT(*) FROM types GROUP BY origin ORDER BY origin")) {
                while (rs.next()) {
                    result.put("types " + rs.getString(1), rs.getLong(2));
                }
            }
            for (String table : Compat.listOf("type_relations", "methods", "fields")) {
                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
                    result.put(table, rs.getLong(1));
                }
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
        return result;
    }

    private TypeInfo loadType(String fqn) {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM types WHERE fqn = ?")) {
            ps.setString(1, fqn);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new TypeInfo(rs.getString("fqn"), rs.getString("package"), rs.getString("simple_name"),
                        rs.getString("outer_fqn"), rs.getString("kind"), split(rs.getString("type_params")),
                        rs.getString("access_modifier"), rs.getInt("is_static") != 0,
                        rs.getInt("is_final") != 0, rs.getInt("is_abstract") != 0, rs.getString("origin"),
                        rs.getString("origin_path"), rs.getInt("line"));
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
    }

    private List<TypeRelation> loadRelations(String fqn) {
        List<TypeRelation> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT r.relation, r.parent_type FROM type_relations r\n"
                + "JOIN types t ON t.id = r.type_id WHERE t.fqn = ? ORDER BY r.id")) {
            ps.setString(1, fqn);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TypeRelation(rs.getString(1), rs.getString(2)));
                }
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
        return list;
    }

    private Map<String, List<MethodInfo>> methodsByName(String fqn) {
        return methodCache.computeIfAbsent(fqn, this::loadMethods);
    }

    private Map<String, List<MethodInfo>> loadMethods(String fqn) {
        Map<String, List<MethodInfo>> map = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT m.* FROM methods m JOIN types t ON t.id = m.type_id WHERE t.fqn = ? ORDER BY m.id")) {
            ps.setString(1, fqn);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MethodInfo m = new MethodInfo(fqn, rs.getString("kind"), rs.getString("name"),
                            split(rs.getString("param_types")), rs.getString("return_type"),
                            split(rs.getString("type_params")), rs.getString("access_modifier"),
                            rs.getInt("is_static") != 0, rs.getInt("is_abstract") != 0,
                            rs.getInt("is_varargs") != 0, rs.getInt("line"));
                    map.computeIfAbsent(m.isConstructor() ? "<init>" : m.name(), k -> new ArrayList<>()).add(m);
                }
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
        return map;
    }

    private Map<String, FieldInfo> loadFields(String fqn) {
        Map<String, FieldInfo> map = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT f.* FROM fields f JOIN types t ON t.id = f.type_id WHERE t.fqn = ? ORDER BY f.id")) {
            ps.setString(1, fqn);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    FieldInfo f = new FieldInfo(fqn, rs.getString("kind"), rs.getString("name"),
                            rs.getString("type"), rs.getString("access_modifier"),
                            rs.getInt("is_static") != 0, rs.getInt("is_final") != 0, rs.getInt("line"));
                    map.putIfAbsent(f.name(), f);
                }
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
        return map;
    }

    // ---------------------------------------------------------------- 書き込み（パッケージ内部）

    private PreparedStatement insertType;
    private PreparedStatement insertRelation;
    private PreparedStatement insertMethod;
    private PreparedStatement insertField;
    private PreparedStatement lastId;

    void begin() {
        try {
            conn.setAutoCommit(false);
            insertType = conn.prepareStatement("INSERT OR IGNORE INTO types (fqn, package, simple_name, outer_fqn, kind, type_params,\n"
                    + "    access_modifier, is_static, is_final, is_abstract, origin, origin_path, line)\n"
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
            insertRelation = conn.prepareStatement(
                    "INSERT INTO type_relations (type_id, relation, parent_type) VALUES (?, ?, ?)");
            insertMethod = conn.prepareStatement("INSERT INTO methods (type_id, kind, name, param_count, param_types, return_type, type_params,\n"
                    + "    access_modifier, is_static, is_abstract, is_varargs, line)\n"
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");
            insertField = conn.prepareStatement("INSERT INTO fields (type_id, kind, name, type, access_modifier, is_static, is_final, line)\n"
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)");
            lastId = conn.prepareStatement("SELECT last_insert_rowid()");
            clearCaches();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot start writing", e);
        }
    }

    void commit() {
        try {
            insertRelation.executeBatch();
            insertMethod.executeBatch();
            insertField.executeBatch();
            conn.commit();
            conn.setAutoCommit(true);
            for (PreparedStatement ps : Compat.listOf(insertType, insertRelation, insertMethod, insertField, lastId)) {
                ps.close();
            }
            clearCaches();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot commit", e);
        }
    }

    /** 書き込みの途中で検索するとき、入れたばかりの行が見えるようにする。 */
    void flush() {
        try {
            insertRelation.executeBatch();
            insertMethod.executeBatch();
            insertField.executeBatch();
            clearCaches();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot write", e);
        }
    }

    private void clearCaches() {
        typeCache.clear();
        relationCache.clear();
        methodCache.clear();
        fieldCache.clear();
    }

    /** 型を入れて id を返す。同じ完全修飾名が既にあれば -1。 */
    long insertType(TypeInfo t) {
        try {
            insertType.setString(1, t.fqn());
            insertType.setString(2, t.packageName());
            insertType.setString(3, t.simpleName());
            insertType.setString(4, t.outerFqn());
            insertType.setString(5, t.kind());
            insertType.setString(6, String.join(SEP, t.typeParams()));
            insertType.setString(7, t.accessModifier());
            insertType.setInt(8, t.isStatic() ? 1 : 0);
            insertType.setInt(9, t.isFinal() ? 1 : 0);
            insertType.setInt(10, t.isAbstract() ? 1 : 0);
            insertType.setString(11, t.origin());
            insertType.setString(12, t.originPath());
            insertType.setInt(13, t.line());
            if (insertType.executeUpdate() == 0) {
                return -1;
            }
            try (ResultSet rs = lastId.executeQuery()) {
                return rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new SymbolDbException("cannot insert type " + t.fqn(), e);
        }
    }

    void updateTypeParams(long typeId, List<String> typeParams) {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE types SET type_params = ? WHERE id = ?")) {
            ps.setString(1, String.join(SEP, typeParams));
            ps.setLong(2, typeId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot update type", e);
        }
    }

    long typeId(String fqn) {
        try (PreparedStatement ps = conn.prepareStatement("SELECT id FROM types WHERE fqn = ?")) {
            ps.setString(1, fqn);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : -1;
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
    }

    void insertRelation(long typeId, TypeRelation r) {
        try {
            insertRelation.setLong(1, typeId);
            insertRelation.setString(2, r.relation());
            insertRelation.setString(3, r.parentType());
            insertRelation.addBatch();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot insert relation", e);
        }
    }

    void insertMethod(long typeId, MethodInfo m) {
        try {
            insertMethod.setLong(1, typeId);
            insertMethod.setString(2, m.kind());
            insertMethod.setString(3, m.name());
            insertMethod.setInt(4, m.paramTypes().size());
            insertMethod.setString(5, String.join(SEP, m.paramTypes()));
            insertMethod.setString(6, m.returnType());
            insertMethod.setString(7, String.join(SEP, m.typeParams()));
            insertMethod.setString(8, m.accessModifier());
            insertMethod.setInt(9, m.isStatic() ? 1 : 0);
            insertMethod.setInt(10, m.isAbstract() ? 1 : 0);
            insertMethod.setInt(11, m.isVarargs() ? 1 : 0);
            insertMethod.setInt(12, m.line());
            insertMethod.addBatch();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot insert method", e);
        }
    }

    void insertField(long typeId, FieldInfo f) {
        try {
            insertField.setLong(1, typeId);
            insertField.setString(2, f.kind());
            insertField.setString(3, f.name());
            insertField.setString(4, f.type());
            insertField.setString(5, f.accessModifier());
            insertField.setInt(6, f.isStatic() ? 1 : 0);
            insertField.setInt(7, f.isFinal() ? 1 : 0);
            insertField.setInt(8, f.line());
            insertField.addBatch();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot insert field", e);
        }
    }

    /** 指定した出どころ（origin_path）の行をすべて消す。 */
    void deleteOriginPath(String originPath) {
        deleteWhere("origin_path = ?", originPath);
    }

    /** 指定した種類（JDK / JAR / SOURCE）の行をすべて消す。 */
    void deleteOrigin(String origin) {
        deleteWhere("origin = ?", origin);
    }

    private void deleteWhere(String condition, String value) {
        String ids = "(SELECT id FROM types WHERE " + condition + ")";
        try {
            for (String table : Compat.listOf("type_relations", "methods", "fields")) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM " + table + " WHERE type_id IN " + ids)) {
                    ps.setString(1, value);
                    ps.executeUpdate();
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM types WHERE " + condition)) {
                ps.setString(1, value);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            throw new SymbolDbException("cannot delete", e);
        }
    }

    boolean upToDate(String originPath, String fingerprint) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT fingerprint FROM sources WHERE origin_path = ?")) {
            ps.setString(1, originPath);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getString(1).equals(fingerprint);
            }
        } catch (SQLException e) {
            throw new SymbolDbException("query failed", e);
        }
    }

    void markIndexed(String originPath, String origin, String fingerprint) {
        try (PreparedStatement ps = conn.prepareStatement("INSERT OR REPLACE INTO sources (origin_path, origin, fingerprint, indexed_at)\n"
                + "VALUES (?, ?, ?, datetime('now'))")) {
            ps.setString(1, originPath);
            ps.setString(2, origin);
            ps.setString(3, fingerprint);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot record source", e);
        }
    }

    private static List<String> split(String joined) {
        if (joined == null || joined.isEmpty()) {
            return Compat.listOf();
        }
        return Compat.listOf(joined.split(SEP));
    }

    @Override
    public void close() {
        try {
            conn.close();
        } catch (SQLException e) {
            throw new SymbolDbException("cannot close", e);
        }
    }
}
