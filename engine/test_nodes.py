#!/usr/bin/env python3
"""
Tugyi Pro engine v7 (phone-proven pattern filter, per Hsu phone tests 2026-11-05).

v9 changes (2026-12-28, Hsu: "Oak ကို AMKT လို probe-all ထည့်ပေး" -
add oak like AMKT, probe-all):
- Oak subscription (6 VLESS WS TLS nodes: SG 3, TH 1, JP 1, US 1,
  from oak6677.github.io/oakk/trial.json's link field) joins as a
  probe-all source for all four countries, same treatment as
  AMKT: country from the node's own name, pattern filter skipped
  (VLESS WS TLS is outside the v4 pattern, so without the
  exception every oak node would be dropped before probing).
  Probe + blocklist + ranking still decide what ships; oak nodes
  are pattern tier 2, so they reach a list only when they probe
  live and the tier-0/1 pool leaves room (TH most likely).

v8 changes (2026-11-27, Hsu: HK removed completely, Thai replaces it;
"Thai, SG, US, JP" are the four countries; AMKT nodes probed
without the pattern filter; two engine jobs run in parallel):
- HK is gone from SOURCES and COUNTRY_KEYWORDS; YLT HK nodes (hk3,
  nw4) now match no country and are dropped. TH is added with the
  AMKT sheet CSV + raw txt as its only sources.
- AMKT sheet CSV is parsed with its Country column as fallback;
  a node's own name/host wins when they disagree (47/48/49 are SG
  by link name, 55 AISPlay is Thai by its .co.th host), matching
  how the AMKT app groups them. VMess country comes from the 'ps'
  remark, since VMess URIs have no '#' fragment.
- AMKT nodes skip the pattern filter (Hsu saw their ms on his
  phone) and are probed right after YLT, so big-list nodes cannot
  crowd them out of MAX_TEST. Other sources keep the v4 filter.
- main() takes country args, so two workflow jobs can split the
  countries (A: sg th, B: us jp) and commit once at the end.

v7.1 changes (2026-11-06, Hsu: "put all of it in the repo"):
- The YLT key is now ALSO committed in the repo as
  engine/ylt-nodes.txt (all 17 nodes, decoded plaintext) and read
  as a source alongside YLT_URL, so the engine does not depend on
  the Google Docs link alone. Identical nodes dedupe. The earlier
  "never publish the URIs" rule was May's own inference from the
  wrong "paid" label - Hsu corrected it: the provider gives the
  key free himself, and the link already serves the same URIs.
- nw4 is HONG KONG (verified 2026-11-06: all 5 nw4 hosts resolve
  via DoH to 112.120.123.140, Hong Kong, HKT Limited) - nw4 nodes
  now go to HK. The direct-IP node (138.2.73.238:50160) is
  SINGAPORE (verified 2026-11-06: ipinfo, Oracle, Kampong
  Loyang) - it now goes to SG. So all 17 YLT nodes are routed.

v7.2 changes (2026-11-06, Hsu: "YLT all at the top"):
- YLT nodes rank FIRST in every country's list, ahead of VLESS.
  Before, VLESS (tier 0) filled 9 of 10 slots and only 1 YLT Hy2
  made the top 10, even though YLT is the phone-proven family
  from Myanmar and GitHub-live VLESS nodes have repeatedly turned
  out Myanmar-dead. Now the order is: YLT first (by tier, then
  ms), then the old order (tier, trusted, ms). SG top 10 becomes
  8 YLT + 2 best others; HK becomes 9 YLT + 1 best other.
- YLT nodes are also probed first: the MAX_TEST candidate cut
  sorts YLT before pattern tier, so a long VLESS list can never
  crowd YLT out of the probe set entirely. The >=1 YLT guarantee
  stays as a safety net.

v7 changes (2026-11-05, Hsu: "add it into my engine"):
- YLT source ADDED: the provider Ye Lin Tun gives his Weather
  Widget key free himself (Hsu 2026-11-05 22:45 - the earlier
  "PAID" label was wrong) and posts the download link publicly in
  his Facebook post (14th upgrade, Tazaungdaing). The link is a
  Google Docs download (uc?export=download) of the same base64
  subscription Hsu sent (17 Hy2 nodes, expires 2026-12-05).
  It is added as a source for SG and HK. After the key expires
  (2026-12-05) this source will go stale; the engine keeps the
  last good output on fetch failure, as always.
- Hostname-region matching: YLT node display names carry no
  country word, so they are matched by their host subdomain
  instead (sg7 -> SG, hk3 -> HK; nw4 = HK since v7.1, verified
  2026-11-06; the direct-IP node = SG since v7.1, verified
  2026-11-06). Any source whose hosts carry a region code works
  the same way.
- Hy2 probe: when a Hy2 node has no explicit sni param, the
  sing-box outbound now sets server_name to the server hostname
  explicitly (same as what the phone does), instead of leaving
  it unset.
- Trusted families: YLT joins CyberShield as a trusted family.
  Both are phone-proven from Myanmar as families, and the GitHub
  probe cannot judge Myanmar connectivity, so their nodes are
  kept even when the probe fails them and rank FIRST within
  their tier (the app's in-app ping check then ranks them and
  drops any n/a). Blocklist still applies.
- Guarantee: at least one YLT node in each country's top 10
  whenever any YLT candidate exists for it. Without this, a
  run where 10 VLESS nodes pass the GitHub probe would crowd
  the phone-proven YLT Hy2 nodes out of sg.txt entirely, even
  though GitHub-live VLESS nodes have repeatedly turned out
  Myanmar-dead while YLT connects from Myanmar. (CyberShield
  being present does not count for this guarantee - Hsu asked
  for YLT specifically.)

v6 changes (2026-11-05, Hsu's YLT notes file, 17 Hysteria2 nodes):
- New region HK (Hong Kong): the YLT subscription Hsu sent has 4 HK
  Hy2 nodes that work from Myanmar; HK is near Myanmar like SG/JP.
  Sources: Au1rxx by-country HK + Radikal Hong_Kong (both verified
  live 2026-11-05) + the usual global lists filtered by HK keywords.
- Hy2 rule relaxed: YLT Hy2 nodes carry NO explicit sni param, yet
  connect from Myanmar - sing-box uses the server hostname as SNI.
  So Hy2 now also passes when the host is a real domain (SNI
  defaults to host); an IP host still needs an explicit sni param.

Sources per country (all verified live on 2026-11-04, pushed that day):
- Au1rxx by-country files (base64, country-specific, SG 216 / JP 148 /
  US 694 at check time; HK verified live 2026-11-05).
- 0xRadikal/Free-v2ray-Configs Countries files (plain text, updated
  every 15 minutes, SG 71 / JP 26 / US 288 at check time;
  Hong_Kong verified live 2026-11-05).
- Global lists, filtered by node display name to that country only:
  NodesRadar v2ray.txt, FastNodes verified.txt, ZorVPN-nodes.txt,
  Pawdroid English sub (US only in practice).
Global lists whose nodes carry no country name (for example
free-nodes/v2rayfree, mostly "unknown") are NOT used, because an
unknown-country node must never be put into an SG/JP/US/HK list.

Dedupe, live-test, ranking and output are as in v1: sing-box
HTTP-over-proxy to http://www.gstatic.com/generate_204, 2 rounds,
>=50% success, median ms ranking, top 10 per country to
output/<country>.txt in original URI form.

Limits, stated plainly:
- At most MAX_TEST nodes per country per run, in source order, so a
  scheduled run stays within GitHub Actions time limits.
- A node that cannot be translated to a sing-box outbound is skipped,
  not counted as live or dead.
- "Live" here means live from the GitHub runner (US/EU), NOT from
  Myanmar. The phone still needs in-country failover #1 -> #2 -> #3.
- On any fetch failure, the previous output file is left untouched.
"""
import base64
import csv
import datetime
import io
import json
import os
import statistics
import subprocess
import sys
import tempfile
import time
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

# YLT Weather Widget key, free from the provider himself (Hsu
# 2026-11-05 22:45; Hsu asked to add it to the engine 22:56).
# Public Google Docs download link from his Facebook post
# (14th upgrade, Tazaungdaing, 2026-11-05). Base64 subscription,
# 17 Hysteria2 nodes, expires 2026-12-05.
YLT_URL = "https://docs.google.com/uc?export=download&id=1PDrkJx2boCgnxjahRjax_hqwi5D8eE8K"

# The same key is ALSO committed in the repo as engine/ylt-nodes.txt
# (Hsu 2026-11-06: "put all of it in the repo") - all 17 nodes,
# decoded plaintext, so the engine does not depend on the Google
# Docs link alone. The link stays as a source too (fresher if the
# provider rotates the key); identical nodes dedupe.
YLT_FILE = "engine/ylt-nodes.txt"


def is_ylt_source(source_url):
    """True for either YLT source: the public Google Docs link or
    the key committed in the repo (engine/ylt-nodes.txt)."""
    return source_url in (YLT_URL, YLT_FILE)


# AMKT free nodes (Hsu, 2026-11-27; owner khaingzaw883495-blip, NOT
# Hsu's app - only the PUBLIC free list is used, never the paid /
# buyer servers). Two views of the same list: the Google Sheet CSV
# is the app's real list (46 rows, with a Country column); the raw
# txt (37 lines) is a subset but holds 2 nodes the sheet lacks
# (170.205.36.116 SG Reality, 5.253.42.164 US Reality). Both are
# fetched; identical nodes dedupe by node_identity().
AMKT_SHEET_URL = "https://docs.google.com/spreadsheets/d/1rJPmAULZqM9M4gICys_EQxUGDGhHmRB2l9DG_xTFR9k/export?format=csv"
AMKT_TXT_URL = "https://raw.githubusercontent.com/khaingzaw883495-blip/amkt-free/main/amkt-free.txt"


def is_amkt_source(source_url):
    """True for either AMKT free-list source (sheet CSV or raw txt)."""
    return source_url in (AMKT_SHEET_URL, AMKT_TXT_URL)


# Oak subscription (Hsu, 2026-12-28: "Oak ကို AMKT လို probe-all
# ထည့်ပေး"). Base64 subscription of 6 VLESS WS TLS nodes (SG 3,
# TH 1, JP 1, US 1), found via oak6677.github.io/oakk/trial.json's
# link field (its key field is truncated in the source, unusable).
# VLESS WS TLS is outside the v4 phone-proven pattern, so oak gets
# the AMKT treatment: country from the node's own name, pattern
# filter skipped, probe + blocklist + ranking decide what ships.
OAK_URL = "https://vip.lovetulip69.com/vip/oakvip"


def is_oak_source(source_url):
    """True for the oak subscription source."""
    return source_url == OAK_URL


def is_probe_all_source(source_url):
    """True for sources probed without the pattern filter (AMKT
    free list, oak subscription): country comes from the node's
    own name/host and every node is probe-tested."""
    return is_amkt_source(source_url) or is_oak_source(source_url)


# Hosts whose AMKT display name carries no country word, routed by
# the sheet's Country column instead (verified 2026-11-27):
# 34.215.61.168 = AMKT04 US node (sheet: United States, AWS
# us-west-2); 18.140.163.191 = AMKT04 SG node (sheet: Singapore,
# AWS ap-southeast-1, same IP as the "30. Singapore" node).
AMKT_HOST_COUNTRY = {
    "34.215.61.168": "us",
    "18.140.163.191": "sg",
}

SOURCES = {
    # (url, already_country_specific)
    "sg": [
        ("https://raw.githubusercontent.com/Au1rxx/free-vpn-subscriptions/main/output/by-country/v2ray-base64-SG.txt", True),
        ("https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main/Countries/Singapore.txt", True),
        # YLT sources retired 2026-12-10: provider expired 2026-12-05
        # and all 7 SG nodes are phone-dead from Myanmar (Termux
        # test); the identities stay in engine/blocklist.txt.
        ("https://radarhub.top/v2ray.txt", False),
        ("https://raw.githubusercontent.com/rtwo2/FastNodes/main/sub/verified.txt", False),
        ("https://raw.githubusercontent.com/hamzawih0/zorVPN/main/ZorVPN-nodes.txt", False),
        ("https://gist.githubusercontent.com/cybershieldvpn/d7981da88de440c4ef8ee9271b32eb6f/raw/cybershieldvpn", False),
        (AMKT_SHEET_URL, False),
        (AMKT_TXT_URL, False),
        (OAK_URL, False),
    ],
    "jp": [
        ("https://raw.githubusercontent.com/Au1rxx/free-vpn-subscriptions/main/output/by-country/v2ray-base64-JP.txt", True),
        ("https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main/Countries/Japan.txt", True),
        ("https://radarhub.top/v2ray.txt", False),
        ("https://raw.githubusercontent.com/rtwo2/FastNodes/main/sub/verified.txt", False),
        ("https://raw.githubusercontent.com/hamzawih0/zorVPN/main/ZorVPN-nodes.txt", False),
        ("https://gist.githubusercontent.com/cybershieldvpn/d7981da88de440c4ef8ee9271b32eb6f/raw/cybershieldvpn", False),
        (AMKT_SHEET_URL, False),
        (AMKT_TXT_URL, False),
        (OAK_URL, False),
    ],
    "us": [
        ("https://raw.githubusercontent.com/Au1rxx/free-vpn-subscriptions/main/output/by-country/v2ray-base64-US.txt", True),
        ("https://raw.githubusercontent.com/0xRadikal/Free-v2ray-Configs/main/Countries/United_States.txt", True),
        ("https://radarhub.top/v2ray.txt", False),
        ("https://raw.githubusercontent.com/rtwo2/FastNodes/main/sub/verified.txt", False),
        ("https://raw.githubusercontent.com/hamzawih0/zorVPN/main/ZorVPN-nodes.txt", False),
        ("https://raw.githubusercontent.com/Pawdroid/Free-servers/main/static/sub_en", False),
        ("https://gist.githubusercontent.com/cybershieldvpn/d7981da88de440c4ef8ee9271b32eb6f/raw/cybershieldvpn", False),
        (AMKT_SHEET_URL, False),
        (AMKT_TXT_URL, False),
        (OAK_URL, False),
    ],
    # TH replaces HK (Hsu, 2026-11-27: "Hk ကို လုံးဂ ဖြုတ်လိုက်မယ်",
    # "Thai ကို အစားထိုး"). Thai nodes come only from AMKT and oak
    # (2026-12-28), so those probe-all sources are the whole list;
    # other sources have no Thai entries and are not listed here.
    "th": [
        (AMKT_SHEET_URL, False),
        (AMKT_TXT_URL, False),
        (OAK_URL, False),
    ],
}

# Phone-verified pattern 2026-11-04 (Hsu, Myanmar network):
# Shadowsocks aes-256-gcm port 19999 nodes connect, while plain
# VMess port 18000 and SS rc4-md5 port 8080 do not. So these nodes
# are tested first and ranked first in the output, ahead of ms order.
# GitHub-runner ms alone does not prove Myanmar connectivity.


def is_ss_19999(uri):
    """True for ss:// nodes with method aes-256-gcm and port 19999.
    SS userinfo may be plain method:password or base64(method:password)."""
    try:
        if not uri.startswith("ss://"):
            return False
        rest = uri[5:].split("#", 1)[0]
        if "@" not in rest:
            return False
        userinfo, hostport = rest.rsplit("@", 1)
        if ":" not in hostport or hostport.rsplit(":", 1)[1] != "19999":
            return False
        method = userinfo.split(":", 1)[0]
        if method == "aes-256-gcm":
            return True
        try:
            decoded = b64decode_padded(userinfo).decode(errors="ignore")
            return decoded.split(":", 1)[0] == "aes-256-gcm"
        except Exception:
            return False
    except Exception:
        return False

# Phone-proven working pattern, Hsu 2026-11-05 (Happ app, Myanmar network).
# SG working file (14 nodes, all connect): VLESS/TCP/Reality, flow
# xtls-rprx-vision, real SNI (apple/yandex/icloud), real browser fp
# (chrome/safari/firefox/ios, never none). Port, SNI brand, fp brand
# and source do NOT decide connection - the 3-part pattern does.
# JP working file (22 nodes, all connect): same VLESS Reality pattern
# PLUS Hysteria2 (TLS 443, SNI = server domain itself, no fp field -
# Hy2 is QUIC/UDP, do NOT apply VLESS Reality criteria to it).
# US working file (9 nodes, all connect): CyberShield SS19999 (6/8
# connect - individual servers can die, e.g. .72/.27) + Radikal US
# VLESS Reality (3 nodes). Radikal US SS19999 does NOT connect, all
# Au1rxx/FastNodes US VLESS in the test were n/a (do not connect).
# Excluded by this rule, even if GitHub-live: VMess WS TLS (connects
# with poor line in SG, names rotate out), plain VMess, SS rc4-md5,
# SS19999 from any source EXCEPT CyberShield, VLESS TLS non-Reality,
# VLESS Reality with fp none or SNI = IP / empty, Trojan (unproven).
REAL_FPS = {"chrome", "safari", "firefox", "ios"}

def _is_ip(host):
    try:
        import ipaddress
        ipaddress.ip_address(host)
        return True
    except Exception:
        return False

def _sni_is_real_domain(uri_query, server):
    sni = uri_query.get("sni", [""])[0] if isinstance(uri_query, dict) else ""
    if not sni or sni == "off":
        return False
    if _is_ip(sni) or sni == server:
        return False
    return "." in sni

def is_vless_reality_proven(uri):
    """VLESS Reality node matching the phone-proven SG/JP pattern."""
    try:
        if not uri.startswith("vless://"):
            return False
        parsed = urllib.parse.urlparse(uri)
        q = urllib.parse.parse_qs(parsed.query)
        if q.get("security", [""])[0] != "reality":
            return False
        if q.get("flow", [""])[0] not in ("xtls-rprx-vision",):
            return False
        if q.get("fp", [""])[0].lower() not in REAL_FPS:
            return False
        if not _sni_is_real_domain(q, parsed.hostname or ""):
            return False
        return True
    except Exception:
        return False

def is_hy2_proven(uri):
    """Hysteria2 node: TLS, SNI present or defaulting to the host.
    No real-SNI/fp requirement (QUIC/UDP, unlike VLESS Reality).
    YLT Hy2 (Hsu, 2026-11-05, 16/17 nodes): no explicit sni param,
    yet connects from Myanmar - sing-box uses the server hostname
    as SNI. So a domain host counts as SNI-present; an IP host
    still needs an explicit sni param (the one YLT IP node used
    sni=www.bing.com with insecure=1)."""
    try:
        if not (uri.startswith("hysteria2://") or uri.startswith("hy2://")):
            return False
        parsed = urllib.parse.urlparse(uri)
        q = urllib.parse.parse_qs(parsed.query)
        if q.get("security", ["tls"])[0] != "tls":
            return False
        sni = q.get("sni", [""])[0]
        if sni and sni != "off":
            return True
        host = parsed.hostname or ""
        return bool(host) and not _is_ip(host) and "." in host
    except Exception:
        return False

def is_working_pattern(uri, source_url, code):
    """True only for phone-proven patterns for that country."""
    if is_vless_reality_proven(uri):
        return True
    if is_hy2_proven(uri):
        return True
    # SS19999 ONLY from CyberShield gist (US family proven; Radikal
    # SS19999 does NOT connect, despite the same port/cipher).
    if code == "us" and "cybershield" in (source_url or "").lower() and is_ss_19999(uri):
        return True
    return False

def pattern_tier(uri, source_url, code):
    if is_vless_reality_proven(uri):
        return 0
    if is_hy2_proven(uri):
        return 1
    return 2  # CyberShield SS19999 (US only)

COUNTRY_KEYWORDS = {
    "sg": ["singapore", "🇸🇬", "新加坡"],
    "jp": ["japan", "🇯🇵", "日本", "tokyo", "osaka"],
    "us": ["united states", "🇺🇸", "美国", "usa"],
    "th": ["thailand", "🇹🇭", "ประเทศไทย"],
}


def vmess_ps(uri):
    """The 'ps' remark of a vmess:// URI (base64 JSON), lowercased.
    VMess URIs carry no '#' fragment, so without this their display
    name is invisible and no country word can ever match them."""
    if not uri.startswith("vmess://"):
        return ""
    try:
        data = json.loads(b64decode_padded(uri[8:]).decode(errors="ignore"))
        return str(data.get("ps", "")).lower()
    except Exception:
        return ""


def node_country_name(uri):
    """Display name from the URI fragment (or the VMess 'ps' remark),
    URL-decoded, lowercased. unquote_plus is needed because some
    lists encode spaces as '+'."""
    if uri.startswith("vmess://"):
        return vmess_ps(uri)
    if "#" not in uri:
        return ""
    return urllib.parse.unquote_plus(uri.split("#", 1)[1]).lower()


# Host subdomains that carry a region code (YLT hosts look like
# <uuid>-<group>.sg7.hyhuawei.com). The direct-IP YLT node
# (138.2.73.238) is Singapore (ipinfo, 2026-11-06, Oracle,
# Kampong Loyang). HK entries (hk3, nw4) were removed 2026-11-27
# with the whole HK region; YLT HK nodes now match no country
# and are dropped, as intended.
HOST_REGION = {
    "sg7": "sg",
}

# Direct-IP hosts have no region subdomain; this one is SG by
# geolocation (see above). Any other IP host still needs an
# explicit sni param and a country word in its display name.
HOST_IP_REGION = {
    "138.2.73.238": "sg",
}


def host_region(uri):
    """Region from the server hostname's region-code subdomain,
    or None. Used when the display name carries no country word."""
    try:
        host = (urllib.parse.urlparse(uri).hostname or "").lower()
    except Exception:
        return None
    for key, code in HOST_REGION.items():
        if f".{key}." in host:
            return code
    if host in HOST_IP_REGION:
        return HOST_IP_REGION[host]
    # .th is Thailand's country domain (e.g. aisplay.ais.co.th,
    # the AMKT AISPlay node the app shows under Thailand).
    if host.endswith(".th"):
        return "th"
    return None


def matches_country(uri, code):
    if host_region(uri) == code:
        return True
    name = node_country_name(uri)
    if not name:
        return False
    if any(kw in name for kw in COUNTRY_KEYWORDS[code]):
        return True
    # Short region codes as whole words in the display name
    # (AMKT names them like "30. SG TG@amktvpn", "47. sg 1",
    # "31. JP TG@amktvpn"). A substring match would false-fire
    # ("msg" contains "sg"), so only whole tokens count.
    return code in name.replace(".", " ").split()


def amkt_country(uri):
    """Country of an AMKT free-list node, from its own display name
    or host - NOT the sheet's Country column, which disagrees with
    the app in two cases and the app grouping is what Hsu sees on
    his phone. Returns a code, or None when the node carries no
    country signal at all (e.g. '57. DtacNOPro' on a CDN host)."""
    try:
        host = (urllib.parse.urlparse(uri).hostname or "").lower()
    except Exception:
        host = ""
    if host in AMKT_HOST_COUNTRY:
        return AMKT_HOST_COUNTRY[host]
    if host.endswith(".th"):
        return "th"
    name = node_country_name(uri)
    if not name:
        return None
    for code, kws in COUNTRY_KEYWORDS.items():
        if any(kw in name for kw in kws):
            return code
    tokens = name.replace(".", " ").split()
    for code in ("sg", "jp", "us", "th"):
        if code in tokens:
            return code
    return None


# Sheet Country column values that map to a Tugyi country. Only
# the four Tugyi countries are listed; anything else (Canada, UK,
# Germany, ...) is dropped, as Hsu decided (TH/SG/US/JP only).
AMKT_SHEET_COUNTRY = {
    "thailand": "th",
    "singapore": "sg",
    "united states": "us",
    "japan": "jp",
}


def decode_amkt_sheet(text):
    """Parse the AMKT Google Sheet CSV export into (uri, country)
    pairs. The node's own name/host wins when it disagrees with
    the sheet (47/48/49 are 'sg' by name though the sheet says
    Thailand; 55 is Thai by host though the sheet says Singapore)
    - that matches how the AMKT app groups them, which is what Hsu
    sees. The sheet's Country column is only the fallback, e.g.
    for '57. DtacNOPro', which carries no country signal itself."""
    items = []
    try:
        for row in csv.DictReader(io.StringIO(text)):
            link = (row.get("Link") or "").strip()
            if "://" not in link:
                continue
            code = amkt_country(link)
            if code is None:
                sheet_country = (row.get("Country") or "").strip().lower()
                code = AMKT_SHEET_COUNTRY.get(sheet_country)
            if code is None:
                continue
            items.append((link, code))
    except Exception as e:
        print(f"[amkt sheet] parse failed: {e}", flush=True)
    return items


TEST_URL = "http://www.gstatic.com/generate_204"
MAX_TEST = int(os.environ.get("TUGYI_MAX_TEST", "100"))
TOP_N = int(os.environ.get("TUGYI_TOP_N", "10"))
WORKERS = int(os.environ.get("TUGYI_WORKERS", "10"))
SING_BOX = os.environ.get("SING_BOX", "./sing-box")


def fetch_text(url):
    req = urllib.request.Request(url, headers={"User-Agent": "TugyiPro-Engine/1.0"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.read().decode(errors="ignore")


def read_source(url):
    """A source is a URL, or a repo-local file (no '://') such as
    engine/ylt-nodes.txt. Local files are read from the checkout;
    the GitHub workflow runs from the repo root."""
    if "://" not in url:
        with open(url, encoding="utf-8") as f:
            return f.read()
    return fetch_text(url)


def decode_subscription(text):
    text = text.strip()
    try:
        decoded = base64.b64decode(text).decode(errors="ignore")
        if "://" in decoded:
            return [l.strip() for l in decoded.splitlines()
                    if l.strip() and not l.strip().startswith("#") and "://" in l]
    except Exception:
        pass
    return [l.strip() for l in text.splitlines()
            if l.strip() and not l.strip().startswith("#") and "://" in l]


def b64decode_padded(s):
    s = s.strip().replace("-", "+").replace("_", "/")
    return base64.b64decode(s + "=" * (-len(s) % 4))


def node_identity(uri):
    """Server identity for dedupe and blocklist: (scheme, credential,
    host, port). Query params and fragment are IGNORED on purpose.
    The old exact-URI key failed twice: (1) the same server+UUID
    reappeared 7-10 times with trivially different query params
    (param order, extra path/encryption flags), wasting most of the
    10 output slots on one server; (2) a blocklisted node came back
    in sg.txt with the same params in a different ORDER, so the
    string comparison missed it (2026-11-05: 206.206.76.75 was in
    blocklist.txt yet back in the output). Identity dedupe collapses
    those variants to one entry, and identity blocklisting catches
    them no matter how the params are ordered. Distinct UUIDs /
    passwords on a shared host/port stay distinct, as before.
    Returns None if the URI has no scheme/host information at all.
    """
    try:
        if "://" not in uri:
            return None
        scheme, rest = uri.split("://", 1)
        body = rest.split("#", 1)[0].split("?", 1)[0]
        userinfo, _, hostport = body.rpartition("@")
        parsed = urllib.parse.urlparse(f"//{hostport}")
        if not parsed.hostname or not parsed.port:
            return None
        # Normalize the credential so the same server matches across
        # encodings (2026-12-10 dead-report loop: phones report the
        # bean's raw credential, sources carry URI userinfo):
        # - SS: base64(method:password) and plain method:password
        #   both become "method:password".
        # - Others: percent-decode (a source may %XX-encode a
        #   password the phone reports decoded).
        credential = userinfo
        if scheme.lower() == "ss":
            try:
                decoded = b64decode_padded(userinfo).decode()
                if ":" in decoded:
                    credential = decoded
            except Exception:
                pass
        else:
            credential = urllib.parse.unquote(userinfo)
        return (scheme.lower(), credential, parsed.hostname.lower(), parsed.port)
    except Exception:
        return None


def node_key(uri):
    """Kept for compatibility: exact URI without fragment. Prefer
    node_identity() for dedupe/blocklist (see above)."""
    try:
        if "://" not in uri:
            return None
        return uri.split("#", 1)[0]
    except Exception:
        return None


def transport_from(net, query, host_fallback=""):
    if net in ("ws", "websocket"):
        t = {"type": "ws", "path": query.get("path", ["/"])[0] or "/"}
        host = query.get("host", [""])[0] or host_fallback
        if host:
            t["headers"] = {"Host": host}
        return t
    if net == "grpc":
        return {"type": "grpc", "service_name": query.get("serviceName", [""])[0] or query.get("path", [""])[0]}
    return None


def tls_from(query, security, sni_fallback=""):
    if security in ("tls", "reality"):
        tls = {"enabled": True}
        sni = query.get("sni", [""])[0] or sni_fallback
        if sni and sni != "off":
            tls["server_name"] = sni
        if query.get("insecure", [""])[0] == "1":
            tls["insecure"] = True
        fp = query.get("fp", [""])[0]
        if fp:
            tls["utls"] = {"enabled": True, "fingerprint": fp}
        if security == "reality":
            pbk = query.get("pbk", [""])[0]
            if not pbk:
                return None
            tls["reality"] = {
                "enabled": True,
                "public_key": pbk,
                "short_id": query.get("sid", [""])[0],
            }
        return tls
    return None


def to_outbound(uri):
    """Translate a node URI to a sing-box outbound dict, or None to skip."""
    scheme, rest = uri.split("://", 1)
    body, _, _frag = rest.partition("#")
    if scheme == "ss":
        userinfo, _, hostport = body.rpartition("@")
        try:
            method, password = b64decode_padded(userinfo).decode().split(":", 1)
        except Exception:
            return None
        parsed = urllib.parse.urlparse(f"//{hostport}")
        if not parsed.hostname or not parsed.port:
            return None
        return {"type": "shadowsocks", "server": parsed.hostname, "server_port": parsed.port,
                "method": method, "password": password}
    if scheme == "trojan":
        parsed = urllib.parse.urlparse(uri)
        query = urllib.parse.parse_qs(parsed.query)
        tls = {"enabled": True}
        sni = query.get("sni", [""])[0]
        if sni:
            tls["server_name"] = sni
        if query.get("insecure", [""])[0] == "1":
            tls["insecure"] = True
        out = {"type": "trojan", "server": parsed.hostname, "server_port": parsed.port,
               "password": parsed.username or "", "tls": tls}
        t = transport_from(query.get("type", ["tcp"])[0], query)
        if t:
            out["transport"] = t
        return out
    if scheme == "vless":
        parsed = urllib.parse.urlparse(uri)
        query = urllib.parse.parse_qs(parsed.query)
        security = query.get("security", [""])[0]
        out = {"type": "vless", "server": parsed.hostname, "server_port": parsed.port,
               "uuid": parsed.username or ""}
        flow = query.get("flow", [""])[0]
        if flow:
            out["flow"] = flow
        tls = tls_from(query, security, parsed.hostname or "")
        if security in ("tls", "reality") and tls is None:
            return None
        if tls:
            out["tls"] = tls
        t = transport_from(query.get("type", ["tcp"])[0], query, query.get("host", [""])[0])
        if t:
            out["transport"] = t
        return out
    if scheme == "vmess":
        try:
            data = json.loads(b64decode_padded(body))
        except Exception:
            return None
        out = {"type": "vmess", "server": data.get("add"), "server_port": int(data.get("port", 0)),
               "uuid": data.get("id"), "security": "auto", "alter_id": int(data.get("aid", 0))}
        if data.get("tls") == "tls":
            out["tls"] = {"enabled": True, "server_name": data.get("sni") or data.get("add")}
        net = data.get("net", "tcp")
        if net == "ws":
            out["transport"] = {"type": "ws", "path": data.get("path") or "/",
                                "headers": {"Host": data.get("host") or ""} if data.get("host") else {}}
        elif net == "grpc":
            out["transport"] = {"type": "grpc", "service_name": data.get("path") or ""}
        return out
    if scheme in ("hy2", "hysteria2"):
        parsed = urllib.parse.urlparse(uri)
        query = urllib.parse.parse_qs(parsed.query)
        tls = {"enabled": True}
        sni = query.get("sni", [""])[0]
        if sni and sni != "off":
            tls["server_name"] = sni
        else:
            # No explicit sni: SNI defaults to the server hostname,
            # same as the phone does (YLT Hy2 nodes rely on this).
            tls["server_name"] = parsed.hostname
        if query.get("insecure", [""])[0] == "1":
            tls["insecure"] = True
        out = {"type": "hysteria2", "server": parsed.hostname, "server_port": parsed.port,
               "password": parsed.username or "", "tls": tls}
        obfs = query.get("obfs", [""])[0]
        if obfs:
            out["obfs"] = {"type": obfs, "password": query.get("obfs-password", [""])[0]}
        return out
    return None


def probe(uri, port):
    """2 rounds via sing-box SOCKS inbound. Returns median ms or None."""
    outbound = to_outbound(uri)
    if outbound is None:
        return "skip", None
    config = {
        "log": {"level": "error"},
        "inbounds": [{"type": "socks", "listen": "127.0.0.1", "listen_port": port}],
        "outbounds": [outbound, {"type": "direct", "tag": "direct"}],
    }
    times = []
    with tempfile.TemporaryDirectory() as td:
        cfg = os.path.join(td, "config.json")
        with open(cfg, "w") as f:
            json.dump(config, f)
        proc = subprocess.Popen([SING_BOX, "run", "-c", cfg],
                                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            time.sleep(1.0)
            for _ in range(2):
                start = time.time()
                r = subprocess.run(
                    ["curl", "-s", "-o", "/dev/null", "-w", "%{http_code}",
                     "--max-time", "5", "--proxy", f"socks5h://127.0.0.1:{port}", TEST_URL],
                    capture_output=True, text=True, timeout=8)
                elapsed = (time.time() - start) * 1000
                if r.stdout.strip() == "204":
                    times.append(elapsed)
        except Exception:
            pass
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=5)
            except Exception:
                proc.kill()
    if len(times) < 1:  # need >=50% of 2 rounds = at least 1 success
        return "dead", None
    return "live", statistics.median(times)


def load_blocklist():
    """Server identities Hsu reported n/a / not connecting from
    Myanmar. Engine can never know Myanmar n/a from a GitHub runner
    - only Hsu's phone can - so these are excluded here and never
    come back in a later run. Each line is parsed with
    node_identity(), so an old full-URI entry and a short
    scheme://credential@host:port entry both block every query
    variant of that server."""
    blocked = set()
    for path in ("engine/blocklist.txt", "blocklist.txt"):
        try:
            with open(path) as f:
                for line in f:
                    line = line.strip()
                    if line and not line.startswith("#"):
                        ident = node_identity(line)
                        if ident is not None:
                            blocked.add(ident)
        except FileNotFoundError:
            pass
    return blocked

BLOCKLIST = load_blocklist()

# ------------------------------------------------------------------
# Full automation (Hsu, 2026-12-10: "အခုလုပ်နေတဲ့ process တွေအကုန်
# engine က လုပ်ရမယ် အသစ်ရှာတာတွေရော" - the engine must do all of
# it itself, including finding new nodes). Three loops, all
# fail-soft (any error keeps the previous behaviour):
#  1. Myanmar dead-report loop: phones running Tugyi Pro report
#     ping-dead node identities to the Lovable proxy; the engine
#     fetches the >=2-device list each run and merges it into the
#     blocklist automatically. No manual Termux test any more.
#  2. Source discovery: GitHub search for recently-updated
#     free-node repos (Hsu's rule: only currently-updated links);
#     subscription files found there join the candidate pool after
#     the same pattern filter + probe as every other source.
#  3. Source health: a source that fails to fetch or yields zero
#     kept nodes 3 runs in a row for a country is dropped
#     automatically and retried after a week.
# State lives in engine/sources-auto.json; the workflow's commit
# job merges both probe jobs' copies (engine/merge_state.py) and
# commits it with the lists.
# ------------------------------------------------------------------

DEAD_LIST_URL = "https://tugyi-pro-download-hub.lovable.app/api/nodes/dead-list"
AUTO_STATE_FILE = "engine/sources-auto.json"
RUN_TS = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _http_get(url, timeout=20):
    req = urllib.request.Request(url, headers={"User-Agent": "tugyi-engine"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def merge_dead_reports(blocked):
    """Fetch phone-reported Myanmar-dead identities (>=2 devices,
    served by the Lovable proxy) and merge the new ones into the
    blocklist, in memory and in engine/blocklist.txt (the workflow
    commits the file back)."""
    try:
        data = json.loads(_http_get(DEAD_LIST_URL).decode())
        idents = []
        for it in data.get("identities", []):
            try:
                ident = (str(it.get("scheme", "")).lower(),
                         str(it.get("credential", "")),
                         str(it.get("host", "")).lower(),
                         int(it.get("port", 0)))
            except Exception:
                continue
            if ident[0] and ident[2] and ident[3]:
                idents.append(ident)
    except Exception as e:
        print(f"[engine] dead-list fetch failed, continuing: {e}", flush=True)
        return blocked
    new = [i for i in idents if i not in blocked]
    if new:
        try:
            with open("engine/blocklist.txt", "a") as f:
                f.write(f"\n# auto {RUN_TS[:10]}: phone-reported dead from "
                        f"Myanmar ({len(new)} identities, >=2 devices)\n")
                for scheme, cred, host, port in new:
                    f.write(f"{scheme}://{cred}@{host}:{port}\n")
        except Exception as e:
            print(f"[engine] blocklist append failed: {e}", flush=True)
        blocked |= set(new)
    print(f"[engine] dead-list: {len(idents)} reported, {len(new)} new blocked",
          flush=True)
    return blocked


def load_auto_state():
    try:
        with open(AUTO_STATE_FILE) as f:
            st = json.load(f)
        if isinstance(st, dict):
            st.setdefault("sources", {})
            st.setdefault("health", {})
            st.setdefault("last_discovery", "")
            return st
    except Exception:
        pass
    return {"sources": {}, "health": {}, "last_discovery": ""}


def save_auto_state(state):
    try:
        with open(AUTO_STATE_FILE, "w") as f:
            json.dump(state, f, indent=1, sort_keys=True)
    except Exception as e:
        print(f"[engine] auto-state save failed: {e}", flush=True)


AUTO_STATE = load_auto_state()


def _health_key(url, code):
    return f"{url}#{code}"


def source_active(url, code, state):
    """False while a source is dropped for this country (3 dead
    runs in a row); a dropped source gets one retry after 7 days."""
    ent = state["health"].get(_health_key(url, code))
    if not ent or not ent.get("dropped"):
        return True
    try:
        dropped_at = datetime.datetime.strptime(
            ent.get("dropped_at", ""), "%Y-%m-%dT%H:%M:%SZ").replace(
            tzinfo=datetime.timezone.utc)
        if (datetime.datetime.now(datetime.timezone.utc) - dropped_at).days >= 7:
            ent["dropped"] = False
            ent["dead_streak"] = 0
            ent["updated_run"] = RUN_TS
            print(f"[engine] retrying dropped source for {code}: {url}",
                  flush=True)
            return True
    except Exception:
        pass
    return False


def record_health(url, code, ok, state):
    key = _health_key(url, code)
    ent = state["health"].setdefault(key, {"dead_streak": 0, "dropped": False})
    if ok:
        ent["dead_streak"] = 0
    else:
        ent["dead_streak"] = int(ent.get("dead_streak", 0)) + 1
        if ent["dead_streak"] >= 3 and not ent.get("dropped"):
            ent["dropped"] = True
            ent["dropped_at"] = RUN_TS
            print(f"[engine] source dropped for {code} "
                  f"(3 dead runs): {url}", flush=True)
    ent["updated_run"] = RUN_TS


def effective_sources(code, state):
    """Manual SOURCES for the country plus auto-discovered sources,
    minus dropped ones."""
    out = []
    for url, specific in SOURCES[code]:
        if source_active(url, code, state):
            out.append((url, specific))
    manual_urls = {u for u, _ in SOURCES[code]}
    for url, ent in state["sources"].items():
        if url in manual_urls:
            continue
        if code not in ent.get("countries", []):
            continue
        if source_active(url, code, state):
            out.append((url, False))
    return out


DISCOVERY_QUERIES = [
    "free v2ray subscription",
    "v2ray free nodes",
    "sing-box free subscription",
    "free proxy subscription nodes",
]
_SUB_NAME_HINTS = ("sub", "node", "v2ray", "config", "countr", "free", "proxy")


def _repo_subscription_urls(full_name, branch):
    """Raw URLs of likely subscription files in a repo (bounded)."""
    try:
        tree = json.loads(_http_get(
            f"https://api.github.com/repos/{full_name}/git/trees/"
            f"{branch}?recursive=1", timeout=25).decode())
    except Exception:
        return []
    out = []
    for item in tree.get("tree", []):
        path = item.get("path", "")
        low = path.lower()
        if item.get("type") != "blob":
            continue
        if not (low.endswith(".txt") or low.endswith(".md")):
            continue
        if any(h in low for h in _SUB_NAME_HINTS):
            out.append(
                f"https://raw.githubusercontent.com/{full_name}/{branch}/{path}")
        if len(out) >= 6:
            break
    return out


def discover_sources(state):
    """Find new free-node sources on GitHub. Only repos pushed in
    the last 7 days (Hsu's rule: added links must be currently
    updated). A URL joins state only if it yields >=5 parseable
    nodes; the pattern filter + probe still decide what ships."""
    if os.environ.get("TUGYI_DISCOVER") != "1":
        return 0
    try:
        last_dt = datetime.datetime.strptime(
            state.get("last_discovery", ""), "%Y-%m-%dT%H:%M:%SZ").replace(
            tzinfo=datetime.timezone.utc)
        if (datetime.datetime.now(datetime.timezone.utc)
                - last_dt).total_seconds() < 6 * 3600:
            print("[engine] discovery skipped (ran <6h ago)", flush=True)
            return 0
    except Exception:
        pass
    since = (datetime.datetime.now(datetime.timezone.utc)
             - datetime.timedelta(days=7)).strftime("%Y-%m-%d")
    added = 0
    seen_repos = set()
    for q in DISCOVERY_QUERIES:
        try:
            url = ("https://api.github.com/search/repositories?q="
                   + urllib.parse.quote(f"{q} pushed:>{since}")
                   + "&sort=updated&order=desc&per_page=8")
            data = json.loads(_http_get(url, timeout=25).decode())
        except Exception as e:
            print(f"[engine] discovery query failed ({q}): {e}", flush=True)
            continue
        for repo in data.get("items", []):
            full = repo.get("full_name", "")
            if not full or full in seen_repos:
                continue
            seen_repos.add(full)
            branch = repo.get("default_branch", "main")
            for raw_url in _repo_subscription_urls(full, branch):
                if raw_url in state["sources"]:
                    continue
                try:
                    text = _http_get(raw_url, timeout=20).decode(errors="ignore")
                except Exception:
                    continue
                uris = [u for u in decode_subscription(text)
                        if node_identity(u) is not None]
                if len(uris) < 5:
                    continue
                countries = [c for c in ("sg", "th", "us", "jp")
                             if any(matches_country(u, c) for u in uris[:200])]
                if not countries:
                    countries = ["sg", "th", "us", "jp"]
                state["sources"][raw_url] = {
                    "countries": countries,
                    "auto": True,
                    "first_seen": RUN_TS,
                    "updated_run": RUN_TS,
                }
                added += 1
                print(f"[engine] discovered source: {raw_url} "
                      f"({len(uris)} nodes, {','.join(countries)})", flush=True)
    state["last_discovery"] = RUN_TS
    print(f"[engine] discovery done: {added} new sources", flush=True)
    return added

def run_country(code):
    seen = set()
    unique = []  # list of (uri, source_url)
    for url, already_specific in effective_sources(code, AUTO_STATE):
        try:
            print(f"[{code}] fetching {url}", flush=True)
            raw = read_source(url)
            if url == AMKT_SHEET_URL:
                # Sheet CSV: country comes from the parser (own
                # name/host first, sheet Country column as fallback).
                items = [(uri, True) for uri, c in decode_amkt_sheet(raw)
                         if c == code]
            elif is_probe_all_source(url):
                # AMKT raw txt / oak subscription: country from the
                # node's own name/host, pattern filter skipped.
                items = [(line, True) for line in decode_subscription(raw)
                         if amkt_country(line) == code]
            else:
                items = [(line, False) for line in decode_subscription(raw)]
        except Exception as e:
            print(f"[{code}] source failed, skipping: {url} ({e})", flush=True)
            record_health(url, code, False, AUTO_STATE)
            continue
        kept = 0
        for line, probe_all in items:
            if not probe_all and not already_specific and not matches_country(line, code):
                continue
            key = node_identity(line)
            if key is None or key in seen:
                continue
            # v4 rule (Hsu: I will not filter myself any more - engine
            # must send only truly working nodes to the app): drop
            # every node that does not match a phone-proven pattern
            # BEFORE live-testing, so MAX_TEST is not wasted on them.
            # EXCEPTION (Hsu, 2026-11-27: TH/SG/US AMKT nodes are
            # probed WITHOUT the pattern filter - check them all,
            # take the best; oak joined 2026-12-28 on the same
            # terms): probe-all nodes skip this filter. The filter
            # still applies to every other source.
            if not probe_all and not is_working_pattern(line, url, code):
                continue
            if key in BLOCKLIST:
                continue
            seen.add(key)
            unique.append((line, url))
            kept += 1
        print(f"[{code}] {url} -> {len(items)} lines, {kept} kept", flush=True)
        record_health(url, code, kept > 0, AUTO_STATE)
    # Trusted families (CyberShield gist, YLT key) are phone-proven
    # from Myanmar as families (Hsu: SS19999 connects, SG VLESS
    # Reality matches the proven pattern; YLT Hy2 "exactly right
    # for Myanmar"), but the GitHub probe cannot judge Myanmar
    # connectivity - a CyberShield SG node passes this filter yet
    # fails the probe, while GitHub-live nodes turn out Myanmar-dead
    # (2026-11-05: all 10 SG nodes GitHub-live, all Myanmar-dead).
    # So a trusted-family node is kept even when the probe fails it;
    # within its tier it ranks FIRST (family phone-proven beats
    # GitHub-only ms), and the app's own in-app ping check then ranks
    # it and drops any n/a, as Hsu instructed. Blocklist still
    # applies (see above).
    # Test pattern-proven nodes in tier order (VLESS Reality, then
    # Hysteria2, then CyberShield SS19999), otherwise the best tier
    # sits past MAX_TEST in a 1000+ node list.
    # YLT first in the probe set too (v7.2): a long VLESS list must
    # never crowd the phone-proven YLT nodes out of MAX_TEST.
    # Probe-all (AMKT + oak) second (2026-11-27, oak 2026-12-28):
    # they must actually be probed, not crowded out by big-list
    # nodes either. Final ranking below is still tier-first.
    unique.sort(key=lambda t: (0 if is_ylt_source(t[1]) else 1,
                               0 if is_probe_all_source(t[1]) else 1,
                               pattern_tier(t[0], t[1], code)))
    print(f"[{code}] pattern-unique={len(unique)}", flush=True)
    candidates = [u for u, _src in unique[:MAX_TEST]]
    print(f"[{code}] testing={len(candidates)}", flush=True)

    results = []
    skipped = 0
    with ThreadPoolExecutor(max_workers=WORKERS) as pool:
        futures = {}
        for i, uri in enumerate(candidates):
            port = 30000 + (i % 5000)
            futures[pool.submit(probe, uri, port)] = uri
        for fut, uri in futures.items():
            status, ms = fut.result()
            if status == "skip":
                skipped += 1
            elif status == "live":
                results.append((ms, uri))
    print(f"[{code}] live={len(results)} skipped={skipped} "
          f"best={results[0][0]:.0f}ms" if results else f"[{code}] live=0 skipped={skipped}", flush=True)
    # Final rank: phone-proven tier first, then CyberShield first
    # within the tier, then GitHub ms (probe-failed CyberShield last
    # within the tier). Ms alone does not prove Myanmar connectivity
    # or line quality.
    src_by_uri = {u: src for u, src in unique}
    live_uris = {uri for _ms, uri in results}
    trusted_dead = [(None, uri) for uri in candidates
                    if uri not in live_uris
                    and is_trusted_family(src_by_uri.get(uri, ""))]
    combined = results + trusted_dead

    def order_key(item):
        ms, uri = item
        src = src_by_uri.get(uri, "")
        return (0 if is_ylt_source(src) else 1,
                pattern_tier(uri, src, code),
                0 if is_trusted_family(src) else 1,
                ms if ms is not None else float("inf"))

    combined.sort(key=order_key)
    out = [uri for _ms, uri in combined]
    print(f"[{code}] output={len(out)} (live={len(results)} "
          f"+ trusted-kept={len(trusted_dead)})", flush=True)
    top = out[:TOP_N]
    # Guarantee at least one YLT node per list when any YLT
    # candidate exists for this country (see v7 docstring).
    # Without this, a run where 10 VLESS nodes pass the GitHub
    # probe crowds the phone-proven YLT nodes out entirely.
    # CyberShield being present does not count - Hsu asked for
    # YLT specifically.
    if top and not any(is_ylt_source(src_by_uri.get(u, "")) for u in top):
        ylt_rest = [u for u in out[TOP_N:]
                    if is_ylt_source(src_by_uri.get(u, ""))]
        if ylt_rest:
            top[-1] = ylt_rest[0]
            print(f"[{code}] YLT guarantee: swapped in "
                  f"{ylt_rest[0][:40]}", flush=True)
    return top


def is_trusted_family(source_url):
    """True for sources whose node family is phone-proven from
    Myanmar (CyberShield gist, YLT key). Their nodes are kept
    even when the GitHub probe fails them and rank first within
    their tier (see run_country)."""
    src = (source_url or "").lower()
    if "cybershield" in src:
        return True
    return is_ylt_source(source_url)


def main():
    # Hsu, 2026-11-27: make the engine faster with two engines.
    # The workflow runs two jobs in parallel, each passing only its
    # own countries ("python3 engine/test_nodes.py sg jp"), so the
    # run takes the slowest job instead of the sum of all countries.
    # No args still runs every country (old behaviour, local runs).
    # Unknown codes are skipped with a warning, so a workflow that
    # lists a country not yet in SOURCES (e.g. "th" before the
    # Thai source is added) does not fail the whole job.
    codes = sys.argv[1:] or list(SOURCES)
    known = []
    for c in codes:
        if c in SOURCES:
            known.append(c)
        else:
            print(f"[engine] unknown country, skipping: {c}", flush=True)
    codes = known
    os.makedirs("output", exist_ok=True)
    # Automation loops (2026-12-10): merge phone-reported dead
    # nodes into the blocklist, discover new sources, then probe.
    global BLOCKLIST
    BLOCKLIST = merge_dead_reports(BLOCKLIST)
    discover_sources(AUTO_STATE)
    for code in codes:
        try:
            top = run_country(code)
        except Exception as e:
            print(f"[{code}] FAILED, keeping previous output: {e}", flush=True)
            continue
        if not top:
            print(f"[{code}] no live nodes, keeping previous output", flush=True)
            continue
        # Write base64-encoded subscription, the standard v2ray format
        # used by Au1rxx and CyberShield. Plain lines FAIL in v2rayNG
        # on Hsu's phone (empty list + Failure, 2026-11-04 23:49),
        # while base64 imports fine there and also works in NekoBox.
        encoded = base64.b64encode(("\n".join(top) + "\n").encode()).decode()
        with open(f"output/{code}.txt", "w") as f:
            f.write(encoded + "\n")
        print(f"[{code}] wrote output/{code}.txt with {len(top)} nodes (base64)", flush=True)
    save_auto_state(AUTO_STATE)


if __name__ == "__main__":
    main()
