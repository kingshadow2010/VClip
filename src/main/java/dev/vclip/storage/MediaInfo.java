package dev.vclip.storage;

import com.google.gson.*;
import dev.vclip.encoder.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

public record MediaInfo(String codec, int width, int height, double duration, boolean audio, double fps) {
    private static double rate(JsonObject stream){
        if(!stream.has("avg_frame_rate"))return 0;
        String[] fraction=stream.get("avg_frame_rate").getAsString().split("/");
        if(fraction.length!=2)return 0;
        double rate=Double.parseDouble(fraction[0])/Double.parseDouble(fraction[1]);
        return rate>0&&Double.isFinite(rate)?rate:0;
    }
    public static MediaInfo probe(Tools tools, Path path) throws IOException, InterruptedException {
        String data = Processes.run(List.of(tools.ffprobe(), "-v","error","-protocol_whitelist","file",
                "-f","mov","-show_entries","stream=codec_name,codec_type,width,height,duration,avg_frame_rate",
                "-of","json",path.toAbsolutePath().toString()), 15);
        try {
            JsonObject video = null;
            boolean audio = false;
            for (JsonElement element : JsonParser.parseString(data).getAsJsonObject().getAsJsonArray("streams")) {
                JsonObject stream = element.getAsJsonObject();
                String type = stream.get("codec_type").getAsString();
                if (type.equals("video") && video == null) video = stream;
                if (type.equals("audio")) audio = true;
            }
            if (video == null) throw new IOException("Missing video stream");
            return new MediaInfo(video.get("codec_name").getAsString(), video.get("width").getAsInt(),
                    video.get("height").getAsInt(), video.get("duration").getAsDouble(), audio,rate(video));
        } catch (RuntimeException e) { throw new IOException("Invalid ffprobe metadata: "+data,e); }
    }
}
