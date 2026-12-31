import test from 'node:test';
import assert from 'node:assert/strict';
import { report as summarize } from './trial.mjs';

const report = (bare, matched) => summarize(bare, matched, 30);
const lines = name => [
    '[Render thread/INFO]: [STDOUT]: TRIAL ' + name + ' 50 25.00 12.50',
    'TIMES ' + name + ' 40.00 50.00 60.00 80.00'
].join('\r\n');
const bare = lines('bare');
const stages = ['capture', 'manual', 'live-dashboard', 'capture-preview', 'capture-export'];
const matched = [
    'TRIAL warm 30 12 7', 'LOAD idle 1500 3 -100.00 70.00 200',
    'LOAD idle 2500 3 25.00 20.00 150',
    ...['idle', 'dashboard', 'paused', 'preview', 'export', ...stages].map(lines),
    ...stages.map(name => {
        const fps = name === 'capture-export' ? 21 : 28;
        return 'CAPTURE_WINDOW libx264 ' + fps + '.00 3 2 4.50 2 ' + name + ' 30 ' + fps + ' 1000000000';
    })
].join('\n');

test('separates render, load and recording measurements', () => {
    const md = report(bare, matched);
    assert.match(md, /\| bare \| 50 \| 25 \| 12\.5 .*— \| — \| — \|/);
    assert.match(md, /\| idle .*25\.00 \| 45\.00 \| 200 \|/);
    assert.match(md, /\| manual \| libx264 \| 30 \| 28 \| 28 \| 1\.000 \| 3 \| 2 \| 4\.5 \| 2 \|/);
    assert.match(md, /replay alone is -7\.00/);
});
test('omits comparisons after encoder fallback', () => {
    assert.match(report(bare, matched.replace('libx264', 'h264_qsv')), /not directly comparable/);
});
test('rejects missing, duplicate or unlabeled stages', () => {
    assert.throws(() => report('', matched), /Missing benchmark/);
    assert.throws(() => report(bare, matched.replace('TIMES manual', 'TIMES warm')), /Missing benchmark/);
    assert.throws(() => report(bare, matched + '\n' + lines('idle')), /duplicate TRIAL/);
    assert.throws(() => report(bare, matched.replace('2 manual 30', '2 unknown 30')), /CAPTURE_WINDOW/);
    assert.throws(() => report(bare, matched.split('\n').slice(0, -1).join('\n')), /Missing benchmark/);
});
test('rejects malformed, empty or inconsistent samples', () => {
    for (const [before, after] of [
        ['50 25.00', '0 25.00'], ['25.00 12.50', 'NaN 12.50'], ['3 2 4.50', '3 2 -1'],
        ['28.00 3', '24.00 3'], ['1000000000', '0'], ['30 28 100', '30 0 100'],
        ['4.50 2', '4.50 4'], ['libx264', '<img>']
    ]) assert.throws(() => report(bare, matched.replace(before, after)), /Invalid/);
});

test('keeps a slow 60 FPS trial visible and describes missing slots accurately', () => {
    const md = summarize(bare, matched.replaceAll(/(CAPTURE_WINDOW .+?) 30 /g, '$1 60 '), 60);
    assert.match(md, /720p at 60 FPS/);
    assert.match(md, /manual \| libx264 \| 60 \| 28 \|/);
    assert.match(md, /Held counts skipped time slots/);
});
test('fails on any target substitution or invalid matrix argument', () => {
    assert.throws(() => summarize(bare, matched, 60), /Unexpected FPS target for capture,/);
    assert.throws(() => summarize(bare, matched.replace('manual 30 ', 'manual 60 '), 30), /Unexpected FPS target for manual/);
    for (const value of [undefined, 0, 120, NaN])
        assert.throws(() => summarize(bare, matched, value), /30 or 60/);
});
