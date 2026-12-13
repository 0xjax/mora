import { describe, expect, test } from "bun:test";
import {
  expandIpaAbbrev,
  hasUnexpandedDash,
  parseLdoceHtml,
  parsePronCodesHtml,
  type LdoceParseWarning,
} from "./ldoce-parser";

describe("LDOCE6++ IPA expansion & structured parser", () => {
  test("expands the 6 canonical IPA fixtures accurately without $ or residual dashes", () => {
    const cases: { word: string; html: string; uk: string; us: string }[] = [
      {
        word: "color",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">ˈkʌlə</span> <span class="amevarpron"><span class="neutral">$</span> -ər</span><span class="neutral">/</span></span>',
        uk: "ˈkʌlə",
        us: "ˈkʌlər",
      },
      {
        word: "computer",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">kəmˈpjuːtə</span> <span class="amevarpron"><span class="neutral">$</span> -ər</span><span class="neutral">/</span></span>',
        uk: "kəmˈpjuːtə",
        us: "kəmˈpjuːtər",
      },
      {
        word: "tomato",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">təˈmɑːtəʊ</span> <span class="amevarpron"><span class="neutral">$</span> -ˈmeɪtoʊ</span><span class="neutral">/</span></span>',
        uk: "təˈmɑːtəʊ",
        us: "təˈmeɪtoʊ",
      },
      {
        word: "water",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">ˈwɔːtə</span> <span class="amevarpron"><span class="neutral">$</span> ˈwɒːtər, ˈwɑː-</span><span class="neutral">/</span></span>',
        uk: "ˈwɔːtə",
        us: "ˈwɒːtər, ˈwɑːtər",
      },
      {
        word: "schedule",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">ˈʃedjuːl, ˈske-</span> <span class="amevarpron"><span class="neutral">$</span> ˈskedʒʊl, -dʒ<i>ə</i>l</span><span class="neutral">/</span></span>',
        uk: "ˈʃedjuːl, ˈskedjuːl",
        us: "ˈskedʒʊl, ˈskedʒəl",
      },
      {
        word: "run",
        html: '<span class="proncodes"><span class="neutral">/</span><span class="pron">rʌn</span><span class="neutral">/</span></span>',
        uk: "rʌn",
        us: "rʌn",
      },
    ];

    for (const c of cases) {
      const warnings: LdoceParseWarning[] = [];
      const res = parsePronCodesHtml(c.html, c.word, undefined, warnings);
      expect(res.uk).toBe(c.uk);
      expect(res.us).toBe(c.us);
      expect(warnings).toHaveLength(0);
      expect(hasUnexpandedDash(res.uk!)).toBe(false);
      expect(hasUnexpandedDash(res.us!)).toBe(false);
    }
  });

  test("handles infix, strong/weak forms, and separate amevariant proncodes", () => {
    expect(expandIpaAbbrev("əkˈnɒlɪdʒ", "-ˈnɑː-")).toBe("əkˈnɑːlɪdʒ");
    expect(expandIpaAbbrev("ˌæbəˈləʊni", "-ˈloʊ-")).toBe("ˌæbəˈloʊni");
    expect(expandIpaAbbrev("ˈeɪʃə", "-ʒə")).toBe("ˈeɪʒə");

    const warnings: LdoceParseWarning[] = [];
    const forPron = parsePronCodesHtml(
      '<span class="proncodes"><span class="neutral">/</span><span class="pron">fə</span><span class="pronstrong"><span class="neutral">;</span> strong</span> <span class="pron">fɔː</span> <span class="amevarpron"><span class="neutral">$</span> fər</span><span class="pronstrong"><span class="neutral">;</span> strong</span> <span class="amevarpron">fɔːr</span><span class="neutral">/</span></span>',
      "for",
      "1",
      warnings,
    );
    expect(forPron.uk).toBe("fə; strong fɔː");
    expect(forPron.us).toBe("fər; strong fɔːr");

    const alumPron = parsePronCodesHtml(
      '<span class="proncodes"><span class="neutral">/</span><span class="pron">ˌæləˈmɪniəm</span><span class="neutral">/</span></span>',
      "aluminium",
      undefined,
      warnings,
      '<span class="proncodes"><span class="neutral">/</span><span class="pron">əˈluːmənəm</span><span class="neutral">/</span></span>',
    );
    expect(alumPron.uk).toBe("ˌæləˈmɪniəm");
    expect(alumPron.us).toBe("əˈluːmənəm");
  });

  test("isolates main senses from popups, thesbox, grambox, and extracts homonyms, collocations & phrasal verbs", () => {
    const html = `
      <a name="x_LDOCE6_record_1" id="x_LDOCE6_record_1"></a>
      <div>
        <span class="entry">
          <span class="entryhead">
            <span class="hwd">record</span><span class="homnum frequent">1</span>
            <span class="proncodes"><span class="neutral">/</span><span class="pron">ˈrekɔːd</span> <span class="amevarpron"><span class="neutral">$</span> -ərd</span><span class="neutral">/</span></span>
            <span class="freq">S1</span> <span class="freq">W1</span> <span class="ac">AWL</span>
            <span class="pos">noun</span> <span class="gram">[countable]</span>
            <span class="buttons">
              <span class="popup-button">Thesaurus</span>
              <div class="at-link"><span class="entry"><span class="popheader popthes">THESAURUS</span><span class="def">SHOULD NOT LEAK</span></span></div>
              <span class="popup-button">Collocations</span>
              <div class="at-link"><span class="entry"><span class="popheader popcollo">COLLOCATIONS FROM THE CORPUS</span><span class="section"><span class="secheading">ADJECTIVE</span><span class="collocate"><span class="colloc collo">fake</span></span></span></span></div>
          </span>
          <span class="sense newline">
            <span class="sensenum">1</span>
            <span class="signpost"><SIGNEN>information</SIGNEN><SIGN>信息</SIGN></span>
            <span class="registerlab">formal</span>
            <span class="def"><EN>written information</EN><TRAN>记录﹐档案</TRAN></span>
            <span class="example"><EXAEN><a href="sound://exa/a.mp3"><img src="img/spkr.png"></a> Keep a record.</EXAEN><EXAMPLE>做个记录。</EXAMPLE></span>
            <span class="gramexa"><span class="propform">record of</span></span>
          </span>
          <span class="tail">
            <span class="collobox"><span class="section"><span class="secheading">verbs</span><span class="collocate"><span class="colloc collo"><COLLOCEN>keep a record</COLLOCEN><COLLOC>保存记录</COLLOC></span></span></span></span>
            <span class="thesbox"><span class="def">THESBOX SHOULD NOT LEAK</span></span>
          </span>
        </span>
      </div>
      <a name="x_LDOCE6_record_2" id="x_LDOCE6_record_2"></a>
      <div>
        <span class="entry">
          <span class="entryhead">
            <span class="hwd">record</span><span class="homnum frequent">2</span>
            <span class="proncodes"><span class="neutral">/</span><span class="pron">rɪˈkɔːd</span> <span class="amevarpron"><span class="neutral">$</span> -ɔːrd</span><span class="neutral">/</span></span>
            <span class="freq">S3</span> <span class="pos">verb</span>
            <span class="inflections">(<span class="pasttense"><span class="infllab">past tense</span> recorded</span> <span class="proncodes"><span class="neutral">/</span><span class="pron">rɪˈkɔːdɪd</span><span class="neutral">/</span></span>)</span>
          </span>
          <span class="sense">
            <span class="def"><EN>to write down</EN><TRAN>记录</TRAN></span>
          </span>
          <span class="phrvbentry">
            <span class="entryhead"><span class="phrvbhwd">record <span class="object">something</span> down</span> <span class="pos">phrasal verb</span></span>
            <span class="sense"><span class="def"><EN>to note down</EN><TRAN>记下</TRAN></span></span>
          </span>
        </span>
      </div>
    `;

    const parsed = parseLdoceHtml("record", html)!;
    expect(parsed).not.toBeNull();
    expect(parsed.uk).toBe("ˈrekɔːd");
    expect(parsed.us).toBe("ˈrekərd");
    expect(parsed.awl).toBe(true);
    expect(parsed.freq).toEqual(["S1", "W1", "S3"]);
    expect(parsed.forms).toEqual(["recorded"]);
    expect(parsed.variants).toHaveLength(2);

    const v1 = parsed.variants[0]!;
    expect(v1.pos).toBe("noun");
    expect(v1.hom).toBe("1");
    expect(v1.gr).toBe("[C]");
    expect(v1.s).toHaveLength(1);
    expect(v1.s[0]!.le).toBe("information");
    expect(v1.s[0]!.lc).toBe("信息");
    expect(v1.s[0]!.rg).toBe("formal");
    expect(v1.s[0]!.cn).toBe("记录，档案");
    expect(v1.s[0]!.pt).toEqual(["record of"]);
    expect(v1.s[0]!.ex?.[0]).toEqual({ en: "Keep a record.", cn: "做个记录。" });
    expect(v1.col).toEqual([{ en: "keep a record", cn: "保存记录", cat: "verbs" }]);

    const v2 = parsed.variants[1]!;
    expect(v2.pos).toBe("verb");
    expect(v2.uk).toBe("rɪˈkɔːd");
    expect(v2.us).toBe("rɪˈkɔːrd");
    expect(v2.pv).toEqual([{ h: "record something down", j: "record down", cn: "记下", en: "to note down" }]);
  });

  test("returns linkTarget for @@@LINK= redirects and null for empty HTML", () => {
    const link = parseLdoceHtml("behavior", "@@@LINK=behaviour\r\n");
    expect(link?.linkTarget).toBe("behaviour");
    expect(link?.variants).toHaveLength(0);
    expect(parseLdoceHtml("empty", "\u0000  ")).toBeNull();
  });
});
