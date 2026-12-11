import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, writeFileSync, readFileSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { classifyPaths, decideBuild, main } from './ci-impact.mjs';

const base = 'a'.repeat(40), head = 'b'.repeat(40);
const decide = (paths, extra = {}) => decideBuild({
  mode: 'github', eventName: 'pull_request', baseSha: base, headSha: head,
  git: () => paths.join('\0') + '\0', ...extra,
});

test('documentation and declared local-only files skip a build', () => {
  for (const path of ['README.md', 'AGENTS.md', 'PLANS.md', 'docs/a.md', 'notes/a.txt',
    '.vscode/settings.json', '.vscode/tasks.json', '.devcontainer/Dockerfile',
    'local-dev/setup.ps1', 'scripts/local-dev/start.mjs']) {
    assert.equal(classifyPaths([path]), true, path);
  }
});

test('runtime, published data, dependencies and pipeline changes always build', () => {
  for (const path of ['src/app.ts', 'app/index.html', 'public/readme.md', 'content/a.md',
    'docs/catalog.csv', 'docs/check.py', 'package.json', 'package-lock.json', 'uv.lock',
    'pyproject.toml', 'requirements.txt', '.python-version', '.node-version', '.nvmrc',
    'scripts/build.mjs', 'scripts/local-readings.mjs', '.github/workflows/ci.yml',
    'vercel.json', '.vscode/source.js', 'README.md.js']) {
    assert.equal(classifyPaths([path]), false, path);
  }
  assert.equal(classifyPaths([]), false);
  assert.equal(classifyPaths(['README.md', 'src/app.ts']), false);
});

test('comparison uses the PR merge base and retains both sides of a rename', () => {
  const calls = [];
  const r = decideBuild({ mode: 'github', eventName: 'pull_request', baseSha: base, headSha: head,
    git: (...args) => { calls.push(args); return 'src/old.ts\0local-dev/new.ts\0'; } });
  assert.equal(r.skip, false);
  assert.ok(calls[0][1].includes('--no-renames'));
  assert.ok(calls[0][1].includes(base + '...' + head));
});

test('normal pushes and previous-deployment comparisons can skip local-only changes', () => {
  assert.equal(decide(['README.md'], { eventName: 'push', ref: 'refs/heads/main' }).skip, true);
  assert.equal(decide(['scripts/local-dev/start.ps1'], { mode: 'vercel' }).skip, true);
});

test('unknown history, errors, empty diff, manual runs and release tags build', () => {
  for (const extra of [{ baseSha: '' }, { baseSha: '0'.repeat(40) }, { headSha: 'bad ref' },
    { eventName: 'workflow_dispatch' }, { eventName: 'push', ref: 'refs/tags/v1.0' },
    { git: () => { throw new Error('missing history'); } }]) {
    assert.equal(decide(['README.md'], extra).skip, false);
  }
  assert.equal(decide([], { git: () => '' }).skip, false);
  assert.equal(decideBuild({ mode: 'vercel' }).skip, false);
});

test('GitHub output fails closed when comparison is missing', () => {
  const dir = mkdtempSync(join(tmpdir(), 'ci-output-'));
  try {
    const out = join(dir, 'out');
    assert.equal(main(['--github'], { CI_EVENT_NAME: 'push', GITHUB_OUTPUT: out }), 0);
    assert.equal(readFileSync(out, 'utf8'), 'skip_build=false\n');
    assert.throws(() => main(['--github'], {}), /GITHUB_OUTPUT/);
    assert.throws(() => main(['unknown'], {}), /Use --github/);
  } finally { rmSync(dir, { recursive: true, force: true }); }
});

test('real git diff handles documentation, mixed commits, and code renamed into local-dev', () => {
  const dir = mkdtempSync(join(tmpdir(), 'ci-impact-'));
  const git = (...args) => execFileSync('git', args, { cwd: dir, encoding: 'utf8' });
  const commit = () => { git('add', '--all'); git('-c', 'user.name=CI Test', '-c',
    'user.email=ci-test@example.invalid', 'commit', '--quiet', '--no-gpg-sign', '-m', 'fixture');
    return git('rev-parse', 'HEAD').trim(); };
  try {
    git('init', '--quiet');
    mkdirSync(join(dir, 'src')); writeFileSync(join(dir, 'src/app.ts'), 'original');
    const first = commit();
    writeFileSync(join(dir, 'README.md'), 'docs'); const docs = commit();
    const actual = (_command, args) => git(...args);
    assert.equal(decideBuild({ mode: 'github', eventName: 'push', baseSha: first,
      headSha: docs, git: actual }).skip, true);
    mkdirSync(join(dir, 'local-dev'));
    git('mv', 'src/app.ts', 'local-dev/app.ts'); const moved = commit();
    assert.equal(decideBuild({ mode: 'github', eventName: 'push', baseSha: docs,
      headSha: moved, git: actual }).skip, false);
  } finally { rmSync(dir, { recursive: true, force: true }); }
});

