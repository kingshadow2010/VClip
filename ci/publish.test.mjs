import assert from 'node:assert/strict';
import test from 'node:test';
import { selected, gameId, metadata, destination } from './publish.mjs';

const jar = 'VClip-2.0.0-MC1.21.11.jar';
const files = [jar, jar + '.sha256'];
const versions = [{ name: '1.21.11', id: 11 }, { name: 'Fabric', id: 22 }];

test('only exact, distinct, approved packages can be selected', () => {
  assert.deepEqual(selected('1.21.11', files), [{ mc: '1.21.11', name: jar }]);
  for (const input of ['', '1.21.x', '1.21.11,', '1.21.11,1.21.11', '26.3', '../1.21.11']) {
    assert.throws(() => selected(input, files));
  }
  assert.throws(() => selected('1.21.11', [jar]));
  assert.throws(() => selected('1.21.11', files.map(f => f.replace('2.0.0', '2.0.0-dev.1'))));
});

test('reject unknown, invalid and ambiguous CurseForge versions', () => {
  assert.throws(() => gameId([], 'Fabric'));
  assert.throws(() => gameId([...versions, ...versions], 'Fabric'));
  assert.throws(() => gameId([{ name: 'Fabric', id: null }], 'Fabric'));
});

test('both services require Fabric API and one exact Minecraft version', () => {
  const { mr, cf } = metadata({ mc: '1.21.11' }, 'project', versions, 'notes');
  assert.deepEqual(mr.game_versions, ['1.21.11']);
  assert.deepEqual(mr.loaders, ['fabric']);
  assert.deepEqual(mr.dependencies, [{ project_id: 'P7dR8mSH', dependency_type: 'required' }]);
  assert.equal(mr.version_number, '2.0.0');
  assert.equal(mr.primary_file, mr.file_parts[0]);
  assert.equal(mr.version_type, 'release');
  assert.equal(cf.releaseType, 'release');
  assert.equal(cf.changelog, mr.changelog);
  assert.deepEqual(cf.gameVersions, [11, 22]);
  assert.deepEqual(cf.relations.projects, [{ slug: 'fabric-api', type: 'requiredDependency' }]);
});

test('require VClip ownership signals and approval before writing', () => {
  const project = { id: 'a12BcD34', slug: 'vclip', project_type: 'mod', status: 'approved',
    source_url: 'https://github.com/kingshadow2010/VClip.git' };
  assert.equal(destination(project), project.id);
  assert.equal(destination(project, project.id), project.id);
  assert.throws(() => destination(project, 'x12BcD34'));
  for (const change of [{ id: '' }, { slug: 'other' }, { project_type: 'modpack' },
    { status: 'processing' }, { status: 'rejected' }, { source_url: null },
    { source_url: project.source_url + '/other' }]) {
    assert.throws(() => destination({...project, ...change}));
  }
});
