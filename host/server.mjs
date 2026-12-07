#!/usr/bin/env node
import fs from 'node:fs';
import fsp from 'node:fs/promises';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import os from 'node:os';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

const MEDIA_ROOT = path.resolve(
  process.env.LAN_MEDIA_ROOT || path.join(os.homedir(), 'Movies'),
);
const PORT = Number(process.env.LAN_MEDIA_PORT || 8765);
const BIND = process.env.LAN_MEDIA_BIND || '0.0.0.0';

const IMAGE_EXT = new Set(['.jpg', '.jpeg', '.png', '.gif', '.webp', '.bmp', '.heic']);
const VIDEO_EXT = new Set([
  '.mp4', '.mkv', '.avi', '.mov', '.m4v', '.webm', '.ts', '.flv', '.wmv', '.mpg', '.mpeg',
]);

function mimeFor(ext) {
  const m = {
    '.mp4': 'video/mp4',
    '.m4v': 'video/mp4',
    '.webm': 'video/webm',
    '.mkv': 'video/x-matroska',
    '.mov': 'video/quicktime',
    '.avi': 'video/x-msvideo',
    '.jpg': 'image/jpeg',
    '.jpeg': 'image/jpeg',
    '.png': 'image/png',
    '.gif': 'image/gif',
    '.webp': 'image/webp',
  };
  return m[ext] || 'application/octet-stream';
}

function kindFor(ext) {
  const lower = ext.toLowerCase();
  if (IMAGE_EXT.has(lower)) return 'image';
  if (VIDEO_EXT.has(lower)) return 'video';
  return 'other';
}

function resolveUnderRoot(relPath) {
  const cleaned = String(relPath || '')
    .replace(/\\/g, '/')
    .replace(/^\/+/, '');
  const segments = cleaned.split('/').filter((s) => s && s !== '.' && s !== '..');
  const joined = path.join(MEDIA_ROOT, ...segments);
  const normalized = path.normalize(joined);
  if (!normalized.startsWith(MEDIA_ROOT)) {
    throw new Error('invalid path');
  }
  return { abs: normalized, rel: segments.join('/') };
}

function sendJson(res, status, body) {
  const data = JSON.stringify(body);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Cache-Control': 'no-store',
  });
  res.end(data);
}

function sendCors(res) {
  res.writeHead(204, {
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, HEAD, OPTIONS',
    'Access-Control-Allow-Headers': 'Range, Content-Type',
  });
  res.end();
}

async function handleBrowse(url) {
  const rel = url.searchParams.get('path') || '';
  const { abs, rel: safeRel } = resolveUnderRoot(rel);
  let stat;
  try {
    stat = await fsp.stat(abs);
  } catch {
    return { status: 404, body: { error: 'not_found' } };
  }
  if (!stat.isDirectory()) {
    return { status: 400, body: { error: 'not_directory' } };
  }
  const names = await fsp.readdir(abs);
  const entries = [];
  for (const name of names) {
    if (name.startsWith('.')) continue;
    const childAbs = path.join(abs, name);
    let childStat;
    try {
      childStat = await fsp.stat(childAbs);
    } catch {
      continue;
    }
    const childRel = safeRel ? `${safeRel}/${name}` : name;
    if (childStat.isDirectory()) {
      entries.push({
        name,
        path: childRel,
        type: 'dir',
      });
      continue;
    }
    const ext = path.extname(name).toLowerCase();
    const kind = kindFor(ext);
    if (kind === 'other') continue;
    entries.push({
      name,
      path: childRel,
      type: kind,
      size: childStat.size,
      modified: childStat.mtimeMs,
    });
  }
  entries.sort((a, b) => {
    if (a.type === 'dir' && b.type !== 'dir') return -1;
    if (a.type !== 'dir' && b.type === 'dir') return 1;
    return a.name.localeCompare(b.name, 'zh-CN');
  });
  return {
    status: 200,
    body: {
      root: MEDIA_ROOT,
      path: safeRel,
      parent: safeRel.includes('/') ? safeRel.replace(/\/[^/]+$/, '') : '',
      entries,
    },
  };
}

function streamFile(req, res, absPath) {
  fs.stat(absPath, (err, stat) => {
    if (err || !stat.isFile()) {
      res.writeHead(404, { 'Access-Control-Allow-Origin': '*' });
      res.end();
      return;
    }
    const ext = path.extname(absPath).toLowerCase();
    const total = stat.size;
    const range = req.headers.range;
    const headers = {
      'Access-Control-Allow-Origin': '*',
      'Accept-Ranges': 'bytes',
      'Content-Type': mimeFor(ext),
    };

    if (range) {
      const match = /^bytes=(\d*)-(\d*)$/.exec(range);
      if (!match) {
        res.writeHead(416, headers);
        res.end();
        return;
      }
      let start = match[1] ? parseInt(match[1], 10) : 0;
      let end = match[2] ? parseInt(match[2], 10) : total - 1;
      if (Number.isNaN(start) || Number.isNaN(end) || start >= total) {
        res.writeHead(416, headers);
        res.end();
        return;
      }
      end = Math.min(end, total - 1);
      const chunk = end - start + 1;
      res.writeHead(206, {
        ...headers,
        'Content-Range': `bytes ${start}-${end}/${total}`,
        'Content-Length': chunk,
      });
      fs.createReadStream(absPath, { start, end }).pipe(res);
      return;
    }

    res.writeHead(200, { ...headers, 'Content-Length': total });
    fs.createReadStream(absPath).pipe(res);
  });
}

const server = http.createServer(async (req, res) => {
  try {
    if (!req.url) {
      res.writeHead(400);
      res.end();
      return;
    }
    const url = new URL(req.url, 'http://localhost');
    if (req.method === 'OPTIONS') {
      sendCors(res);
      return;
    }
    if (req.method !== 'GET' && req.method !== 'HEAD') {
      res.writeHead(405, { 'Access-Control-Allow-Origin': '*' });
      res.end();
      return;
    }

    if (url.pathname === '/api/health') {
      sendJson(res, 200, { ok: true });
      return;
    }

    if (url.pathname === '/api/config') {
      const ifaces = os.networkInterfaces();
      const ips = [];
      for (const list of Object.values(ifaces)) {
        if (!list) continue;
        for (const item of list) {
          if (item.family === 'IPv4' && !item.internal) ips.push(item.address);
        }
      }
      sendJson(res, 200, {
        port: PORT,
        root: MEDIA_ROOT,
        ips,
      });
      return;
    }

    if (url.pathname === '/api/browse') {
      const result = await handleBrowse(url);
      sendJson(res, result.status, result.body);
      return;
    }

    if (url.pathname.startsWith('/file/')) {
      const rel = decodeURIComponent(url.pathname.slice('/file/'.length));
      let abs;
      try {
        abs = resolveUnderRoot(rel).abs;
      } catch {
        res.writeHead(400, { 'Access-Control-Allow-Origin': '*' });
        res.end();
        return;
      }
      if (req.method === 'HEAD') {
        fs.stat(abs, (err, stat) => {
          if (err || !stat.isFile()) {
            res.writeHead(404, { 'Access-Control-Allow-Origin': '*' });
            res.end();
            return;
          }
          res.writeHead(200, {
            'Access-Control-Allow-Origin': '*',
            'Content-Length': stat.size,
          });
          res.end();
        });
        return;
      }
      streamFile(req, res, abs);
      return;
    }

    res.writeHead(404, { 'Access-Control-Allow-Origin': '*' });
    res.end();
  } catch (e) {
    console.error(e);
    sendJson(res, 500, { error: 'server_error' });
  }
});

if (!fs.existsSync(MEDIA_ROOT)) {
  console.error(`媒体目录不存在: ${MEDIA_ROOT}`);
  process.exit(1);
}

server.listen(PORT, BIND, () => {
  console.log(`Lan Media Host`);
  console.log(`  根目录: ${MEDIA_ROOT}`);
  console.log(`  监听: http://${BIND === '0.0.0.0' ? '0.0.0.0' : BIND}:${PORT}`);
  console.log(`  浏览 API: /api/browse?path=`);
});