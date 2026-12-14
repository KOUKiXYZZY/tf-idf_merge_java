package jmerge;

/** 禁止領域の置き場所を決める規則。 */
@FunctionalInterface
public interface RegionRule {
    Placement decide(Place place);

    /**
     * 既定の規則。その位置に left だけの行がなければ置く。あれば、前後の行が両方で同じ場合に限り、
     * MOD と DEL は left の行を捨てて置き、ADD は衝突。それ以外は衝突。
     */
    RegionRule DEFAULT = place -> {
        if (place.leftOnlyLines().isEmpty()) {
            return Placement.HERE;
        }
        if (place.anchoredBefore() && place.anchoredAfter() && place.region().kind() != RegionKind.ADD) {
            return Placement.REPLACE_LEFT_LINES;
        }
        return Placement.CONFLICT;
    };
}
