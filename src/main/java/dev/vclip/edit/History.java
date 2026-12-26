package dev.vclip.edit;

import java.util.ArrayDeque;

public final class History {
    private final ArrayDeque<Cut> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private Cut current;
    public History(Cut first){current=first;}
    public Cut current(){return current;}
    public boolean canUndo(){return !undo.isEmpty();}
    public boolean canRedo(){return !redo.isEmpty();}
    public void apply(Cut next){
        if(current.equals(next))return;
        undo.push(current);
        if(undo.size()>100)undo.removeLast();
        redo.clear();
        current=next;
    }
    public void step(boolean back){
        var from=back?undo:redo;
        if(from.isEmpty())return;
        (back?redo:undo).push(current);
        current=from.pop();
    }
}
