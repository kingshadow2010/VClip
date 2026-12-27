package dev.vclip.edit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LutsTest {
    static final String BLACK="LUT_3D_SIZE 2\n"+"0 0 0\n".repeat(8);
    @Test void acceptsLimitedCubesOnly(){
        for(String bad:new String[]{"",BLACK+"0 1 0",BLACK.replace("SIZE 2","SIZE 34"),"TITLE Bogus\nLUT_1D_SIZE 2",
                BLACK.replace("0 0 0","NaN 0 0"),"DOMAIN_MIN 0 -1 0\n"+BLACK,BLACK.substring(0,BLACK.length()-6)}){
            assertThrows(IOException.class,()->Luts.normalize("test",bad.getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(IllegalArgumentException.class,()->new Luts.Look("../unsafe","Example"));
    }
    @Test void importRoundTrip()throws Exception{
        var source=Files.createTempFile(Luts.inbox(),"cube-", ".cube");
        Luts.Look look=null;
        try{
            Files.writeString(source,"# test\nTITLE \"Table\"\nDOMAIN_MAX 1 1 1\n"+BLACK);
            look=Luts.install(source);
            assertEquals(look,Luts.install(source));
            assertTrue(Luts.library().contains(look));
            assertTrue(Luts.imports().contains(source));
            Files.writeString(look.path(),"changed");
            var target=look;
            assertThrows(IOException.class,()->Luts.verify(target));
            Files.delete(look.path());
            assertThrows(IOException.class,()->Luts.verify(target));
        }finally{
            if(look!=null)Files.deleteIfExists(look.path());
            Files.deleteIfExists(source);
        }
    }
}
