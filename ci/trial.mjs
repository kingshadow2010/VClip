const playback = ['idle', 'dashboard', 'paused', 'preview', 'export'];
const recording = ['capture', 'manual', 'live-dashboard', 'capture-preview', 'capture-export'];

function measurements(log, stages) {
    const rows = new Map(stages.map(name => [name, { cpu: [], host: [], heap: [] }]));
    for (const line of log.split(/\r?\n/)) {
        const found = /(?:^|\s)(TRIAL|TIMES|LOAD|CAPTURE_WINDOW)\s+(.+)$/.exec(line);
        if (!found) continue;
        const kind = found[1];
        const fields = found[2].trim().split(/\s+/);
        const name = fields[kind === 'CAPTURE_WINDOW' ? 6 : 0];
        const row = rows.get(name);
        const fail = () => { throw Error('Invalid or duplicate ' + kind + ' for ' + (row ? name : 'unknown stage')); };
        if (!row) {
            if (kind === 'CAPTURE_WINDOW') fail();
            continue; // warm-up, setup and teardown
        }
        const number = (i, min = 0, integer = false) => {
            const value = Number(fields[i]);
            if (!/^-?\d+(?:\.\d+)?$/.test(fields[i]) || !Number.isFinite(value) ||
                value < min || (integer && !Number.isSafeInteger(value))) fail();
            return value;
        };
        if (kind === 'TRIAL') {
            if (row.fps || fields.length !== 4) fail();
            row.fps = [number(1, 1, true), number(2, 0.01), number(3, 0.01)];
        } else if (kind === 'TIMES') {
            if (row.times || fields.length !== 5) fail();
            row.times = [1, 2, 3, 4].map(i => number(i));
            if (row.times[1] > row.times[2] || row.times[2] > row.times[3]) fail();
        } else if (kind === 'LOAD') {
            if (fields.length !== 6) fail();
            number(1, 1, true);
            number(2, 1, true);
            for (const [i, samples] of [[3, row.cpu], [4, row.host], [5, row.heap]]) {
                const reading = number(i, -100, i === 5);
                if (i < 5 && reading > 100) fail();
                if (reading >= 0) samples.push(reading);
            }
        } else {
            if (!recording.includes(name) || row.window || fields.length !== 10 ||
                !/^[a-z0-9_.-]+$/i.test(fields[0])) fail();
            const fps = number(1, 0.01);
            const depth = number(5, 0, true);
            const target = number(7, 1, true);
            const frames = number(8, 1, true);
            const ns = number(9, 1, true);
            if (depth > 3 || Math.abs(fps - frames * 1e9 / ns) > 0.005001) fail();
            row.window = [fields[0], target, fps, frames, (ns / 1e9).toFixed(3),
                number(2, 0, true), number(3, 0, true), number(4), depth];
        }
    }
    for (const [name, row] of rows) {
        if (!row.fps || !row.times || (recording.includes(name) && !row.window))
            throw Error('Missing benchmark data for ' + name);
    }
    return rows;
}

function median(values) {
    if (!values.length) return '—';
    const ordered = [...values].sort((a, b) => a - b);
    const mid = Math.floor(ordered.length / 2);
    return ((ordered[mid] + ordered[Math.floor((ordered.length - 1) / 2)]) / 2).toFixed(2);
}

function table(headings, rows) {
    const line = fields => '| ' + fields.join(' | ') + ' |';
    return [line(headings), line(headings.map(() => '---')), ...rows.map(line)].join('\n');
}

export function report(bare, matched, expectedFps) {
    if (expectedFps !== 30 && expectedFps !== 60) throw Error('Expected a 30 or 60 FPS trial');
    const all = [...measurements(bare, ['bare']), ...measurements(matched, [...playback, ...recording])];
    const windows = all.filter(([, row]) => row.window);
    for (const [name, row] of windows) {
        if (row.window[1] !== expectedFps)
            throw Error('Unexpected FPS target for ' + name + ', expected ' + expectedFps + ' and got ' + row.window[1]);
    }
    const byName = new Map(windows);
    const capture = byName.get('capture').window;
    const concurrent = byName.get('capture-export').window;
    const comparison = capture[0] === concurrent[0]
        ? 'Encoded FPS with export minus replay alone is ' + (concurrent[2] - capture[2]).toFixed(2) + '.'
        : 'Capture encoder changed during the run. FPS differences are not directly comparable.';
    return [
        '## 720p at ' + expectedFps + ' FPS on the Linux software renderer',
        'Bare runs Fabric without VClip. Idle runs VClip with recording off. These results describe this runner only.',
        table(['Stage', 'Frames', 'Median FPS', '1% low', 'p50 ms', 'p95 ms', 'p99 ms', 'Max ms',
            'Client CPU %', 'Host CPU %', 'Peak heap MiB'], all.map(([name, r]) => [
                name, ...r.fps, ...r.times, median(r.cpu), median(r.host), r.heap.length ? Math.max(...r.heap) : '—'])),
        'CPU columns show sample medians. Heap and queue peaks are sampled. A dash means no usable sample.',
        '### Recording windows',
        table(['Stage', 'Encoder', 'Target', 'Encoded FPS', 'Frames', 'Seconds', 'Held', 'Dropped',
            'Mean latency ms', 'Peak queue'], windows.map(([name, row]) => [name, ...row.window])),
        'Encoded FPS counts distinct encoder output pictures. Held counts skipped time slots. ' +
            'Dropped includes rejected or displaced frames and readback overruns. The counters may overlap. ' + comparison
    ].join('\n\n');
}
