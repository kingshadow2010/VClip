import test from 'node:test';
import assert from 'node:assert/strict';
import {identify, inspect, row} from './trial-media.mjs';

const seeds = ['a.mp4', 'b.mp4'];
const clips = [...seeds, 'c.mp4', 'd.mp4', 'd (1).mp4'];
const exports = ['edit.mp4', 'edit (1).mp4'];
const log = [
    '[Render thread/INFO] [STDOUT]: TRIAL_OUTPUT edit.mp4',
    'TAKE_RESULT Recording saved · c.mp4',
    'TRIAL_OUTPUT edit (1).mp4',
    'TRIAL_AUTO Clip saved · d.mp4 · video only',
    'TRIAL_BIND Screenshot saved · shot.png',
    '[STDOUT]: TRIAL_BIND Clip saved · d (1).mp4'
].join('\r\n');

test('correlates the two source clips, three saves and two exports by name', () => {
    const data = identify(log, seeds, [...clips].reverse(), [...exports].reverse());
    assert.equal(data.length, 7);
    assert.equal(data.filter(r => r.capture).length, 5);
    assert.equal(data.find(r => r.role === 'F8').name, 'd (1).mp4');
    assert.equal(data.find(r => r.role === 'Export 2').name, 'edit (1).mp4');
});

test('old files, missing acknowledgements and duplicate notifications fail', () => {
    assert.throws(() => identify(log.replace('c.mp4', 'a.mp4'), seeds, clips, exports), /reused/);
    assert.throws(() => identify(log.replace('TRIAL_BIND Clip', 'FAILED Clip'), seeds, clips, exports), /Missing/);
    assert.throws(() => identify(log + '\nTAKE_RESULT Recording saved · c.mp4', seeds, clips, exports), /Duplicate/);
    assert.throws(() => identify(log.replace('edit (1)', 'edit'), seeds, clips, exports), /reused/);
    assert.throws(() => identify(log, seeds, [...clips, 'extra.mp4'], exports), /distinct/);
    assert.throws(() => identify(log, seeds, clips, ['edit.mp4', '../edit.mp4']), /Invalid MP4/);
});

function sample() {
    return {
        streams: [{index: 1, codec_type: 'video', codec_name: 'h264', width: 1280, height: 720,
            start_time: '0.010000', duration: '1.000000'}],
        frames: Array.from({length: 25}, (_, i) => ({stream_index: 1,
            best_effort_timestamp_time: (0.01 + 0.04 * i).toFixed(6)}))
    };
}

test('does not infer 60 FPS, unique pictures or audio from container defaults', () => {
    const input = sample();
    input.streams[0].avg_frame_rate = '60/1';
    input.frames.splice(4, 2);
    const data = inspect(input, true);
    assert.equal(data.frames, 23);
    assert.equal(data.rate, 23);
    assert.equal(Math.round(data.max), 120);
    assert.equal(Math.round(data.p95), 40);
    assert.match(row('Manual', data), /23\.00 \| 40\.00 \| 120\.00 \| No audio/);
});

test('measures stream offsets separately for each track and ignores interleaved audio PTS', () => {
    const input = sample();
    input.frames.splice(2, 0, {stream_index: 0, nb_samples: 1024, best_effort_timestamp_time: '0.0'},
        {stream_index: 2, nb_samples: 1024, best_effort_timestamp_time: '0.025'});
    input.streams.push({index: 0, codec_type: 'audio', start_time: '0.0', duration: '1.03'},
        {index: 2, codec_type: 'audio', start_time: '0.025', duration: '0.98'});
    const result = inspect(input, true);
    assert.equal(result.frames, 25);
    assert.match(row('F8', result), /-10\.0 \/ 20\.0, 15\.0 \/ -5\.0/);
    input.streams[1].duration = 'N/A';
    assert.throws(() => inspect(input, true), /audio duration/);
    input.streams[1].duration = '1.03';
    input.frames[3].nb_samples = 0;
    assert.throws(() => inspect(input, true), /No decoded samples/);
});

test('rejects absent, corrupt, duplicate and reversed presentation times', () => {
    const input = sample();
    for (const value of [null, 'N/A', '', ' ', undefined, Infinity, false, '0.01', '-0.5']) {
        input.frames[1].best_effort_timestamp_time = value;
        assert.throws(() => inspect(input, true), /presentation time/);
    }
    input.frames.length = 1;
    assert.throws(() => inspect(input, true), /Insufficient/);
});

test('capture requirements do not force the editor to use the same output profile', () => {
    const input = sample();
    const video = input.streams[0];
    video.width = 1920;
    assert.throws(() => inspect(input, true), /1280x720/);
    Object.assign(video, {width: 1280, codec_name: 'av1'});
    assert.throws(() => inspect(input, true), /H.264/);
    assert.equal(inspect(input, false).codec, 'av1');
    video.duration = '0';
    assert.throws(() => inspect(input, false), /Empty/);
    video.duration = null;
    assert.throws(() => inspect(input, false), /Invalid/);
    input.streams = [];
    assert.throws(() => inspect(input, false), /exactly one/);
});
