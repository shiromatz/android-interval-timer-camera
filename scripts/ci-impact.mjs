// Only paths that cannot affect published output belong in this allowlist.
// local-dev/ and scripts/local-dev/ are reserved for manual local development;
// runtime code, CI and build scripts must never import files from these folders.
import { execFileSync } from 'node:child_process';
import { appendFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export function isLocalOnlyPath(path) {
  return /^(?:(?:docs|notes)\/.*\.(?:md|txt)|(?:AGENTS|PLANS|README)\.md)$/.test(path)
    || /^\.vscode\/(?:settings|extensions|launch|tasks)\.json$/.test(path)
    || /^(?:\.devcontainer|local-dev|scripts\/local-dev)\/.+$/.test(path);
}

export function classifyPaths(paths) {
  return paths.length > 0 && paths.every(isLocalOnlyPath);
}

export function decideBuild({ mode, eventName, ref, baseSha, headSha = 'HEAD', git = execFileSync }) {
  if (mode === 'github' && (!['push', 'pull_request'].includes(eventName) || ref?.startsWith('refs/tags/'))) {
    return { skip: false, reason: 'Manual, release-tag or unsupported event' };
  }
  const validSha = (value) => typeof value === 'string' && /^[0-9a-f]{7,64}$/i.test(value) && !/^0+$/.test(value);
  if (!validSha(baseSha) || (headSha !== 'HEAD' && !validSha(headSha))) {
    return { skip: false, reason: 'No valid comparison base or head' };
  }
  let paths;
  try {
    const range = mode === 'github' && eventName === 'pull_request'
      ? baseSha + '...' + headSha : baseSha + '..' + headSha;
    // Include both sides of renames so moving executable code into a docs/local
    // directory cannot incorrectly suppress a required build.
    paths = git('git', ['diff', '--name-only', '--no-renames', '-z', range, '--'], { encoding: 'utf8' })
      .split('\0').filter(Boolean);
  } catch {
    return { skip: false, reason: 'Comparison unavailable; retain normal build' };
  }
  return classifyPaths(paths)
    ? { skip: true, reason: 'Only prose or explicitly local development files changed' }
    : { skip: false, reason: 'Runtime, data, dependencies, CI/configuration or no changes' };
}

export function main(args = process.argv.slice(2), env = process.env) {
  const mode = args[0] === '--vercel' ? 'vercel' : args[0] === '--github' ? 'github' : null;
  if (!mode) throw new Error('Use --github or --vercel');
  const decision = decideBuild(mode === 'vercel'
    ? { mode, baseSha: env.VERCEL_GIT_PREVIOUS_SHA }
    : { mode, eventName: env.CI_EVENT_NAME, ref: env.CI_REF,
        baseSha: env.CI_BASE_SHA, headSha: env.CI_HEAD_SHA });
  if (mode === 'github') {
    if (!env.GITHUB_OUTPUT) throw new Error('GITHUB_OUTPUT is required');
    appendFileSync(env.GITHUB_OUTPUT, 'skip_build=' + decision.skip + '\n');
  }
  console.log((decision.skip ? 'Skip build: ' : 'Build: ') + decision.reason);
  // Vercel's ignored-build protocol uses 0 to skip and 1 to build.
  return mode === 'vercel' ? (decision.skip ? 0 : 1) : 0;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  process.exitCode = main();
}

