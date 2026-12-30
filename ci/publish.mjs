import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { readFileSync, readdirSync } from 'node:fs';
import { pathToFileURL } from 'node:url';

const version = '2.0.0';
const tag = 'v' + version;
const repo = 'kingshadow2010/VClip';
const modrinth = 'https://api.modrinth.com/v2';
const curseforge = 'https://minecraft.curseforge.com/api';

function check(ok, message) {
  if (!ok) throw new Error(message);
}

export function selected(input, files) {
  const targets = input.split(',').map(value => value.trim());
  check(new Set(targets).size === targets.length, 'Duplicate target');
  return targets.map(mc => {
    check(/^(1\.21(\.[1-9][0-9]?)?|26\.[1-4])$/.test(mc), 'Invalid Minecraft version');
    const name = 'VClip-' + version + '-MC' + mc + '.jar';
    check(files.includes(name) && files.includes(name + '.sha256'), 'Missing verified package for ' + mc);
    return { mc, name };
  });
}

export function gameId(versions, game) {
  const matches = versions.filter(v => v.name === game);
  check(matches.length === 1 && Number.isSafeInteger(matches[0].id), 'Unknown or ambiguous CurseForge target ' + game);
  return matches[0].id;
}

export function metadata({mc}, project, versions, notes) {
  const title = 'VClip Studio ' + version + ' · Fabric ' + mc;
  return {
    mr: {
      name: title, version_number: version, project_id: project,
      changelog: notes, version_type: 'release', loaders: ['fabric'], game_versions: [mc],
      dependencies: [{project_id: 'P7dR8mSH', dependency_type: 'required'}],
      file_parts: ['jar'], primary_file: 'jar', featured: false
    },
    cf: {
      displayName: title, releaseType: 'release', changelog: notes, changelogType: 'markdown',
      gameVersions: [gameId(versions, mc), gameId(versions, 'Fabric')],
      relations: {projects: [{slug: 'fabric-api', type: 'requiredDependency'}]}
    }
  };
}

async function request(url, headers, form) {
  const response = await fetch(url, {
    headers: {'User-Agent': 'kingshadow2010/VClip/2.0.0 (github.com/' + repo + ')', ...headers},
    redirect: 'error', signal: AbortSignal.timeout(120000),
    method: form ? 'POST' : 'GET', body: form
  });
  check(response.ok, new URL(url).hostname + ' returned HTTP ' + response.status);
  return response.json();
}

function upload(key, data, part, item) {
  const form = new FormData();
  form.append(key, JSON.stringify(data));
  form.append(part, new Blob([item.bytes], { type: 'application/java-archive' }), item.name);
  return form;
}

export function destination(project, expectedId) {
  const source = project.source_url?.replace(/\/$/, '').replace(/\.git$/i, '').toLowerCase();
  check(project.slug === 'vclip' && project.project_type === 'mod' &&
    /^[a-zA-Z0-9]{8}$/.test(project.id || '') && (!expectedId || project.id === expectedId) &&
    source === ('https://github.com/' + repo).toLowerCase(), 'Modrinth project mismatch');
  check(project.status === 'approved', 'Modrinth project is not approved for public release');
  return project.id;
}

async function publish() {
  const env = process.env;
  check(env.GITHUB_REPOSITORY === repo && env.GITHUB_REF === 'refs/tags/' + tag &&
    env.GITHUB_EVENT_NAME === 'push' && env.GITHUB_SHA === env.APPROVED_SHA &&
    /^[0-9a-f]{40}$/.test(env.GITHUB_SHA), 'Release commit is not approved');
  const gh = (...args) => execFileSync('gh', args, {encoding: 'utf8'}).trim();
  check(gh('api', 'repos/' + repo + '/commits/main', '--jq', '.sha') === env.GITHUB_SHA, 'main moved');
  check(gh('api', 'repos/' + repo + '/commits/' + tag, '--jq', '.sha') === env.GITHUB_SHA, 'Tag moved');
  const cf = env.CURSEFORGE_PROJECT_ID;
  check(cf === '1896846', 'CurseForge project mismatch');
  check(env.MODRINTH_TOKEN && env.CURSEFORGE_TOKEN, 'Missing upload credential');
  const mrHeaders = {Authorization: env.MODRINTH_TOKEN};
  const cfHeaders = {'X-Api-Token': env.CURSEFORGE_TOKEN};
  const notes = readFileSync('docs/releases/' + version + '.md', 'utf8');
  const targets = selected(env.APPROVED_GAMES, readdirSync('dist'));
  const project = await request(modrinth + '/project/vclip', mrHeaders);
  const mr = destination(project, env.MODRINTH_PROJECT_ID);
  const existing = await request(modrinth + '/project/' + mr + '/version', mrHeaders);
  check(!existing.some(v => v.version_number === version), 'Inspect existing Modrinth uploads before proceeding');
  const versions = await request(curseforge + '/game/versions', cfHeaders);
  const assets = [];
  for (const item of targets) {
    const path = 'dist/' + item.name;
    item.bytes = readFileSync(path);
    const hash = createHash('sha256').update(item.bytes).digest('hex');
    check(readFileSync(path + '.sha256', 'utf8').trim() === hash + '  ' + item.name, 'Checksum mismatch');
    execFileSync('node', ['ci/check-jar.mjs', item.mc, version, path], {stdio: 'inherit'});
    Object.assign(item, metadata(item, mr, versions, notes));
    assets.push(path, path + '.sha256');
  }

  // Never clobber assets or automatically retry a POST with an unknown outcome.
  gh('release', 'create', tag, '--verify-tag', '--draft', '--title', 'VClip Studio ' + version,
    '--notes-file', 'docs/releases/' + version + '.md', ...assets);
  for (const item of targets) {
    const result = await request(modrinth + '/version', mrHeaders, upload('data', item.mr, 'jar', item));
    const sha512 = createHash('sha512').update(item.bytes).digest('hex');
    check(result.project_id === mr && result.files.some(f => f.filename === item.name && f.hashes.sha512 === sha512),
      'Verify Modrinth upload manually');
    console.log(item.mc, 'Modrinth version', result.id);
    const submitted = await request(curseforge + '/projects/' + cf + '/upload-file', cfHeaders,
      upload('metadata', item.cf, 'file', item));
    check(Number.isSafeInteger(submitted.id), 'Missing CurseForge receipt');
    console.log(item.mc, 'CurseForge file submitted, check moderation', submitted.id);
  }
  gh('release', 'edit', tag, '--draft=false');
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await publish();
}
