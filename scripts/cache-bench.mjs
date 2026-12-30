#!/usr/bin/env node
// 文章详情缓存压测脚本（Node 18+，无第三方依赖）
//
// 用法：
//   node scripts/cache-bench.mjs --url=http://localhost:8081/column/api/1/2 --concurrency=500 --total=2000
//
// 参数：
//   --url         目标地址（默认 http://localhost:8081/column/api/1/2）
//   --concurrency 并发连接数（默认 50）
//   --total       总请求数（默认 500）
//   --timeout     单请求超时毫秒（默认 30000）
//   --warmup      预热请求数，串行执行（默认 0）
//
// 注意：测「缓存失效瞬间」时不要开 --warmup，否则预热会把缓存先重建好。
// 成功判定：HTTP 200。任一请求非 200 时进程退出码为 1。

import http from 'node:http';
import { performance } from 'node:perf_hooks';

const USAGE = `用法: node scripts/cache-bench.mjs [--url=URL] [--concurrency=50] [--total=500] [--timeout=30000] [--warmup=0]`;

function parseArgs(argv) {
  const args = {
    url: 'http://localhost:8081/column/api/1/2',
    concurrency: 50,
    total: 500,
    timeout: 30000,
    warmup: 0,
  };
  for (const a of argv) {
    if (a === '--help' || a === '-h') {
      console.log(USAGE);
      process.exit(0);
    }
    const m = /^--([a-zA-Z]+)=(.*)$/.exec(a);
    if (!m) {
      console.error(`无法识别的参数: ${a}\n${USAGE}`);
      process.exit(2);
    }
    const key = m[1];
    const value = m[2];
    if (!(key in args)) {
      console.error(`未知参数 --${key}\n${USAGE}`);
      process.exit(2);
    }
    args[key] = key === 'url' ? value : Number(value);
  }
  if (!Number.isInteger(args.concurrency) || args.concurrency <= 0) {
    throw new Error('--concurrency 必须是正整数');
  }
  if (!Number.isInteger(args.total) || args.total <= 0) {
    throw new Error('--total 必须是正整数');
  }
  if (!Number.isInteger(args.warmup) || args.warmup < 0) {
    throw new Error('--warmup 必须是非负整数');
  }
  if (!Number.isFinite(args.timeout) || args.timeout <= 0) {
    throw new Error('--timeout 必须是正数');
  }
  return args;
}

function requestOnce(agent, urlObj, timeoutMs) {
  return new Promise((resolve) => {
    const start = performance.now();
    let settled = false;
    const finish = (result) => {
      if (settled) return;
      settled = true;
      resolve({ ms: performance.now() - start, ...result });
    };

    const req = http.get(urlObj, { agent }, (res) => {
      res.resume(); // 丢弃响应体但读完，保证 keep-alive 连接可复用
      res.on('end', () => finish({ ok: res.statusCode === 200, status: res.statusCode }));
      res.on('error', (e) => finish({ ok: false, status: 0, error: e.code || e.message }));
    });
    req.setTimeout(timeoutMs, () => {
      req.destroy(new Error('timeout'));
    });
    req.on('error', (e) => finish({ ok: false, status: 0, error: e.code || e.message }));
  });
}

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[Math.max(0, idx)];
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const urlObj = new URL(args.url);

  const agent = new http.Agent({
    keepAlive: true,
    maxSockets: args.concurrency,
    maxFreeSockets: args.concurrency,
  });

  // 预热（串行，默认 0；失效瞬间场景不要开）
  for (let i = 0; i < args.warmup; i++) {
    const r = await requestOnce(agent, urlObj, args.timeout);
    if (!r.ok) {
      console.error(`warmup 请求失败: status=${r.status} error=${r.error || ''}`);
    }
  }

  const results = new Array(args.total);
  let next = 0;
  const t0 = performance.now();

  async function worker() {
    while (true) {
      const i = next++;
      if (i >= args.total) return;
      results[i] = await requestOnce(agent, urlObj, args.timeout);
    }
  }

  const workerCount = Math.min(args.concurrency, args.total);
  await Promise.all(Array.from({ length: workerCount }, () => worker()));

  const elapsed = performance.now() - t0;
  agent.destroy();

  const ok = results.filter((r) => r.ok);
  const errors = results.length - ok.length;
  const latencies = ok.map((r) => r.ms).sort((a, b) => a - b);
  const sum = latencies.reduce((a, b) => a + b, 0);

  const statusCount = {};
  for (const r of results) {
    const key = r.ok ? String(r.status) : `ERR:${r.error || r.status}`;
    statusCount[key] = (statusCount[key] || 0) + 1;
  }

  const fmt = (n) => (Math.round(n * 10) / 10).toFixed(1);

  console.log('');
  console.log('================ cache-bench 结果 ================');
  console.log(`url         : ${args.url}`);
  console.log(`concurrency : ${args.concurrency}`);
  console.log(`total       : ${args.total}`);
  console.log(`success     : ${ok.length} / ${args.total}  (errors: ${errors})`);
  console.log(`status      : ${JSON.stringify(statusCount)}`);
  console.log(`duration    : ${(elapsed / 1000).toFixed(2)} s`);
  console.log(`QPS         : ${fmt(args.total / (elapsed / 1000))}`);
  if (latencies.length > 0) {
    console.log(
      `latency(ms) : min=${fmt(latencies[0])}  avg=${fmt(sum / latencies.length)}  ` +
        `p50=${fmt(percentile(latencies, 50))}  p95=${fmt(percentile(latencies, 95))}  ` +
        `p99=${fmt(percentile(latencies, 99))}  max=${fmt(latencies[latencies.length - 1])}`
    );
  } else {
    console.log('latency(ms) : (no successful requests)');
  }
  console.log('==================================================');
  console.log('');

  process.exitCode = errors > 0 ? 1 : 0;
}

main().catch((e) => {
  console.error('cache-bench 运行失败:', e.message);
  process.exit(1);
});
