import {execFileSync} from 'node:child_process';
import {readFileSync, readdirSync} from 'node:fs';
import {join} from 'node:path';
import {identify, inspect, row} from './trial-media.mjs';

const clips = 'run/bench/clips';
const exports = 'run/bench/vclip/exports';
const files = dir => readdirSync(dir, {withFileTypes: true})
    .filter(f => f.isFile() && f.name.endsWith('.mp4')).map(f => f.name);
const records = identify(readFileSync('matched.log', 'utf8'),
    readFileSync('seed-clips.txt', 'utf8').trimEnd().split(/\r?\n/), files(clips), files(exports));

console.log('### Decoded trial media\n');
console.log('| Source | Codec | Size | Seconds | Frames | Frames/s | p95 gap ms | Max gap ms | Audio start / end relative to video (ms) |');
console.log('|---|---|---|---:|---:|---:|---:|---:|---|');
for (const {role, name, capture} of records) {
    const path = join(capture ? clips : exports, name);
    try {
        execFileSync('ffmpeg', ['-nostdin', '-v', 'error', '-xerror', '-i', path,
            '-map', '0:v:0', '-map', '0:a?', '-f', 'null', '-'], {timeout: 120000});
        const probe = execFileSync('ffprobe', ['-v', 'error', '-show_streams', '-show_frames', '-show_entries',
            'stream=index,codec_type,codec_name,width,height,start_time,duration:frame=stream_index,best_effort_timestamp_time,nb_samples',
            '-of', 'json', path], {encoding: 'utf8', maxBuffer: 16 * 1024 * 1024, timeout: 120000});
        console.log(row(role, inspect(JSON.parse(probe), capture)));
    } catch (cause) {
        throw new Error('Trial media validation failed for ' + role, {cause});
    }
}
console.log('\nDecoded frames include repeated pictures. Stream offsets measure container timing only.');
