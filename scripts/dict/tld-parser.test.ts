import { describe, expect, test } from "bun:test";
import { decodeHtml, parseTldHtml } from "./tld-parser";

describe("TLD structured parser", () => {
  test("parses rich entry (run) with sorted COCA, exam tags, Collins stars, ratios, inflections", () => {
    const html = `<link rel="stylesheet" href="p.css"/><div class="hwrap"><h2>run</h2><div class="git"><span class="ipa">[rʌn]</span><span class="frm">ran, run, running, runs</span></div><hr/></div><div class="pf"><a class="amefile" href="sound://ameProns/run1.mp3"><img src="lus.png"></a><a class="brefile" href="sound://breProns/run.mp3"><img src="luk.png"></a></div><div class="word-frequency"><span class="label label-primary">CET4</span><span class="label label-warning">考研</span><div class="level level1"><div class="round roundRed"></div></div><div class="level level2"><div class="round roundRed"></div></div><div class="level level3"><div class="round roundRed"></div></div><div class="level level4"><div class="round roundRed"></div></div><div class="level level5"><div class="round roundRed"></div></div></div><div class="coca"><span class="pos">n</span><span class="rank">1255</span><div class="total">35153</div><div class="table"><div class="spoken"><div class="freq">4683</div></div><div class="fiction"><div class="freq">4434</div></div><div class="magazine"><div class="freq">7756</div></div><div class="newspaper"><div class="freq">15291</div></div><div class="academic"><div class="freq">2989</div></div></div><span class="pos">v</span><span class="rank">202</span><div class="total">203041</div><div class="table"><div class="spoken"><div class="freq">42236</div></div><div class="fiction"><div class="freq">56221</div></div><div class="magazine"><div class="freq">43306</div></div><div class="newspaper"><div class="freq">48491</div></div><div class="academic"><div class="freq">12787</div></div></div></div><div class="coca2">跑(<font color=orangered>65%</font>)，奔跑(<font color=orangered>8%</font>)</div><div class="gdc"><div class="dcb"><span class="pos">n.</span><span class="dcn">奔跑；赛跑</span></div><div class="dcb"><span class="pos">vt.</span><span class="dcn">管理，经营</span></div></div><script src="fy.js"></script>`;

    const parsed = parseTldHtml("run", html)!;
    expect(parsed).not.toBeNull();
    expect(parsed.entry.w).toBe("run");
    expect(parsed.entry.ipa).toBe("[rʌn]");
    expect(parsed.entry.frm).toEqual(["ran", "run", "running", "runs"]);
    expect(parsed.entry.ex).toEqual(["CET4", "考研"]);
    expect(parsed.entry.st).toBe(5);
    expect(parsed.entry.au).toBe(3);
    // COCA 编译期已按 rank 升序排好：verb (#202) 排在 noun (#1255) 前
    expect(parsed.entry.coca?.map((c) => [c.pos, c.rk])).toEqual([
      ["verb", 202],
      ["noun", 1255],
    ]);
    expect(parsed.entry.coca?.[0]?.g).toEqual([42236, 56221, 43306, 48491, 12787]);
    expect(parsed.entry.rat).toEqual([
      ["跑", 65],
      ["奔跑", 8],
    ]);
    expect(parsed.entry.defs).toEqual([
      { p: "n.", t: "奔跑；赛跑" },
      { p: "vt.", t: "管理，经营" },
    ]);
    expect(parsed.rank).toBe(202);
    expect(parsed.brief).toBe("n. 奔跑；赛跑");
  });

  test("parses lemma (went), grades (absurde), web defs (dnt/dne), quotes (deq), and epfd", () => {
    const went = parseTldHtml(
      "went",
      `<div class="hwrap"><h2>went</h2><div class="git"><span class="ipa">[went]</span></div><span class="onm">原型:</span><span class="orm">went 是 go 的过去式</span><hr/></div>`,
    )!;
    expect(went.entry.lem).toEqual({ target: "go", desc: "went 是 go 的过去式" });

    const absurde = parseTldHtml(
      "absurde",
      `<div class="hwrap"><h2>absurde</h2><span class="onm">级别:</span><span class="qrm">absurder, absurdest</span><hr/></div><div class="gdc"><div class="dcb"><span class="dnt">[网络]</span><span class="dne">曾几；生命荒谬</span></div></div>`,
    )!;
    expect(absurde.entry.grd).toEqual(["absurder", "absurdest"]);
    expect(absurde.entry.defs).toEqual([{ p: "[网络]", t: "曾几；生命荒谬", w: 1 }]);

    const quote = parseTldHtml(
      "5 o'clock shadows",
      `<div class="hwrap"><h2>5 o'clock shadows</h2><hr/></div><div class="gdc"><div class="dcb"><span class="dcn">Short beard stubble.</span></div><div class="dcb"><span class="deq">&gt; &quot;Rough night?&quot;</span></div></div>`,
    )!;
    expect(quote.entry.defs).toEqual([
      { t: "Short beard stubble." },
      { q: 1, t: '"Rough night?"' },
    ]);

    const phrase = parseTldHtml(
      "take off",
      `<div class="hwrap"><h2>take off</h2><hr/></div><div class="pf"></div><sup>1333</sup><div class="epfd"><span class="freq"><b><font>freq.</font></b></span> 1944</div><div class="epfd"><span class="dict"><b><font>dict.</font></b></span> 152</div>`,
    )!;
    expect(phrase.entry.epfd).toEqual({ rank: 1333, freq: 1944, dict: 152 });
  });

  test("drops empty / null-only records and decodes HTML entities", () => {
    expect(parseTldHtml("-breaker", "\u0000")).toBeNull();
    expect(decodeHtml("Tom &amp; Jerry &#39;s &quot;ok&quot;")).toBe(`Tom & Jerry 's "ok"`);
  });
});
