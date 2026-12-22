package jedit.ast;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.JavaSource;
import jedit.Rewriter;
import jedit.ast.decl.AstDeclarations;
import jedit.ast.expr.AstExpressions;
import jedit.ast.stmt.AstStatements;

/**
 * 内部用。JavaSource 1 つ分の、構文のクラスの木。構文木を前順で 1 回たどって AstNode をすべて作り、親子をつなぐ。
 * 文法のノードから、そこを指す AstNode を引くのにも使う。
 */
public final class Ast {
    private final JavaSource source;
    private final CompilationUnit root;
    private final Map<ParserRuleContext, AstNode> byContext = new IdentityHashMap<>();
    /** すべての AstNode（前順）。 */
    private final List<AstNode> all = new ArrayList<>();

    /** 内部用。source の構文木をたどって、構文のクラスの木を作る。 */
    public Ast(JavaSource source) {
        this.source = source;
        this.root = new CompilationUnit(source, source.tree());
        byContext.put(root.context, root);
        all.add(root);
        visit(root.context, root);
    }

    /** context の子孫をたどる。AstNode になるノードは parent の子にし、その中身はそのノードの子にする。 */
    private void visit(ParserRuleContext context, AstNode parent) {
        if (context.children == null) {
            return;
        }
        for (ParseTree child : context.children) {
            if (!(child instanceof ParserRuleContext)) {
                continue;
            }
            ParserRuleContext c = (ParserRuleContext) child;
            AstNode node = create(c);
            if (node == null) {
                visit(c, parent);
            } else {
                node.parent = parent;
                parent.children.add(node);
                byContext.put(c, node);
                all.add(node);
                visit(c, node);
            }
        }
    }

    /** このノードを指すクラスを、種類ごとの決め方で順に試し、最初に決まったものを返す。どれでもなければ null。 */
    private AstNode create(ParserRuleContext context) {
        AstNode node = AstExpressions.create(source, context);
        if (node == null) {
            node = AstParts.create(source, context);
        }
        if (node == null) {
            node = AstStatements.create(source, context);
        }
        return node != null ? node : AstDeclarations.create(source, context);
    }

    /** 内部用。ファイル全体。 */
    public CompilationUnit root() {
        return root;
    }

    /** ちょうどこのノードを指す AstNode。なければ null。 */
    AstNode at(ParserRuleContext context) {
        return byContext.get(context);
    }

    /** 内部用。このノード自身か、これを含むいちばん内側の AstNode。 */
    public AstNode enclosing(ParserRuleContext context) {
        for (ParserRuleContext p = context; p != null; p = p.getParent()) {
            AstNode node = byContext.get(p);
            if (node != null) {
                return node;
            }
        }
        return null;
    }

    /** 内部用。すべての AstNode が持つ編集を rw に流す。どれかが流したら true。 */
    public boolean apply(Rewriter rw) {
        boolean changed = false;
        for (AstNode node : all) {
            changed |= node.apply(rw);
        }
        return changed;
    }
}
