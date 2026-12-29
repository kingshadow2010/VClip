package dev.vclip.gui;

/** Exercise the actual photo workspace hit map after the isolated F9 capture.
 * Wait for both the asynchronous edit and the following UI draw before clicking. */
final class PhotoTrial {
    String notice;
    int step;
    private double due;
    private String project;
    private int readyStep=-1;

    boolean advance(Studio ui,double now) {
        if(now<due)return false;
        if(step==0){
            var file=ui.engine.library.shelves.images().stream()
                    .filter(e->notice.endsWith(e.name())).findFirst().orElse(null);
            if(file==null)return false;
            ui.editPhoto(file);
            ui.dirty=true;
            project="Trial "+file.name().substring(0,file.name().lastIndexOf('.'));
        }else{
            var photo=ui.photo.session;
            if(!photo.error.isEmpty())throw new IllegalStateException(photo.error);
            if(photo.loading||photo.saving||photo.preview==null){
                due=now+.45;
                return false;
            }
            // Completion can race the previous draw, leaving a disabled button
            // in its hit map. Require a fresh frame after each async operation.
            if(readyStep!=step&&(step==1||step==3||step==4||step==5||step==7)){
                readyStep=step;
                ui.dirty=true;
                due=now+.35;
                return false;
            }
            int w=ui.W,h=ui.H;
            boolean rotated=photo.preview.width()==photo.before.height()&&photo.preview.height()==photo.before.width();
            switch(step){
                case 1->ui.click(w-148,137); // Transform
                case 2->{
                    require(ui.modal!=null,"Transform menu");
                    ui.click(w/2,(h-78-5*43)/2+80+2*43); // Rotate
                }
                case 3->{
                    require(rotated&&photo.undoable(),"Rotation");
                    ui.click(w-398,34);
                }
                case 4->{
                    require(!rotated&&photo.redoable(),"Undo");
                    ui.click(w-312,34);
                }
                case 5->{
                    require(rotated&&photo.changed(),"Redo");
                    ui.click(w-482,34);
                }
                case 6->{
                    require(ui.editing(),"Save as dialog");
                    ui.input(project);
                    ui.submit();
                }
                case 7->{
                    require(project.equals(photo.name)&&!photo.changed(),"Project save");
                    ui.click(w-100,34);
                }
                case 8->{
                    require(ui.modal!=null,"PNG menu");
                    ui.click(w/2,(h-78-2*43)/2+80);
                }
                case 9->{
                    require(photo.output.endsWith(".png"),"Export");
                    System.out.println("TRIAL_PHOTO "+project+" "+photo.output);
                    return true;
                }
                default->throw new IllegalStateException("Photo step "+step);
            }
        }
        step++;
        due=now+.65;
        return false;
    }

    private static void require(boolean ok,String action){
        if(!ok)throw new IllegalStateException(action+" failed in photo workspace");
    }
}
