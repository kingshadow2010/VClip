function inventory(names, expected, kind) {
    const items = new Set(names);
    if (items.size !== expected || names.length !== expected) {
        throw new Error('Expected ' + expected + ' distinct ' + kind + ' files');
    }
    for (const name of items) {
        if (typeof name !== 'string' || !/^[^/\\\r\n]+\.mp4$/.test(name)) throw new Error('Invalid MP4 name');
    }
    return items;
}

// Only inspect files enumerated from the disposable world. A log line is never a path to open.
export function identify(log, initial, captures, exports) {
    const seeds = inventory(initial, 2, 'seed');
    const clips = inventory(captures, 5, 'capture');
    const outputs = inventory(exports, 2, 'export');
    const records = [];
    function consume(pool, name, role, capture) {
        if (!pool.delete(name)) throw new Error(role + ' output missing or reused');
        records.push({name, role, capture});
    }
    let next = 0;
    for (const name of seeds) consume(clips, name, 'Seed ' + ++next, true);
    const roles = new Map([
        ['TAKE_RESULT Recording saved', 'Manual'],
        ['TRIAL_AUTO Clip saved', 'Replay'],
        ['TRIAL_BIND Clip saved', 'F8']
    ]);
    let jobs = 0;
    for (const line of log.split(/\r?\n/)) {
        const saved = line.match(/(?:^|\s)(TAKE_RESULT Recording saved|TRIAL_AUTO Clip saved|TRIAL_BIND Clip saved) · (.+\.mp4)(?: · video only)?\s*$/);
        if (saved) {
            if (!roles.has(saved[1])) throw new Error('Duplicate save notification');
            consume(clips, saved[2], roles.get(saved[1]), true);
            roles.delete(saved[1]);
        }
        const published = line.match(/(?:^|\s)TRIAL_OUTPUT (.+\.mp4)\s*$/);
        if (published) consume(outputs, published[1], 'Export ' + ++jobs, false);
    }
    if (roles.size || clips.size || outputs.size) throw new Error('Missing save or export notification');
    return records;
}

function numeric(value, field) {
    const decimal = typeof value === 'string' && /^-?\d+(?:\.\d+)?$/.test(value);
    if ((!decimal && typeof value !== 'number') || !Number.isFinite(Number(value))) {
        throw new Error('Invalid ' + field);
    }
    return Number(value);
}

export function inspect(probe, capture) {
    const videos = probe.streams.filter(s => s.codec_type === 'video');
    if (videos.length !== 1) throw new Error('Expected exactly one video stream');
    const video = videos[0];
    const {width, height, index, codec_name: codec} = video;
    if (![width, height, index].every(Number.isInteger) || width < 1 || height < 1 || index < 0 ||
            typeof codec !== 'string' || !/^[a-z0-9_]+$/.test(codec)) throw new Error('Invalid video metadata');
    if (capture && (width !== 1280 || height !== 720 || codec !== 'h264')) {
        throw new Error('Capture must be H.264 at 1280x720');
    }
    const duration = numeric(video.duration, 'video duration');
    if (duration <= 0) throw new Error('Empty video stream');
    const pts = probe.frames.filter(f => f.stream_index === index)
        .map(f => numeric(f.best_effort_timestamp_time, 'presentation time'));
    if (pts.length < 2) throw new Error('Insufficient decoded frames');
    const gaps = [];
    for (let i = 1; i < pts.length; ++i) {
        const gap = pts[i] - pts[i - 1];
        if (gap <= 0) throw new Error('Non-increasing presentation time');
        gaps.push(gap * 1000);
    }
    gaps.sort((a, b) => a - b);
    const audio = probe.streams.filter(s => s.codec_type === 'audio').map(stream => {
        if (!Number.isInteger(stream.index) || !probe.frames.some(f =>
                f.stream_index === stream.index && Number.isInteger(f.nb_samples) && f.nb_samples > 0)) {
            throw new Error('No decoded samples for audio stream');
        }
        const offset = numeric(stream.start_time, 'audio start') - numeric(video.start_time, 'video start');
        const length = numeric(stream.duration, 'audio duration');
        if (length <= 0) throw new Error('Empty audio stream');
        return {startMs: offset * 1000, endMs: (offset + length - duration) * 1000};
    });
    return {codec, width, height, duration, frames: pts.length, rate: pts.length / duration,
        p95: gaps[Math.ceil(gaps.length * 0.95) - 1], max: gaps.at(-1), audio};
}

export function row(role, data) {
    const {codec, width, height, duration, frames, rate, p95, max, audio} = data;
    const offsets = audio.map(a => a.startMs.toFixed(1) + ' / ' + a.endMs.toFixed(1)).join(', ');
    return '| ' + [role, codec, width + '×' + height, duration.toFixed(3), frames, rate.toFixed(2),
        p95.toFixed(2), max.toFixed(2), offsets || 'No audio'].join(' | ') + ' |';
}
