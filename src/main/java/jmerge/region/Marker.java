package jmerge.region;

/** 禁止領域の印 1 つ。start が true なら開始、false なら終了。 */
@lombok.Value
public class Marker {
    RegionKind kind;
    boolean start;
    String id;
    int line;
}
