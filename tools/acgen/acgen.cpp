// Генерира таблици със сигнали за климатици чрез IRremoteESP8266 (IRac).
// Изход (текст): T|протокол|модел ; X|име|freq|времена ; S|режим|темп|вентилатор|люлеене|freq|времена
#include <cstdio>
#include <functional>
#include <string>
#include <vector>
#include "IRac.h"
#include "IRutils.h"
#include "IRsend_test.h"
using stdAc::fanspeed_t; using stdAc::opmode_t; using stdAc::state_t; using stdAc::swingv_t;
typedef std::vector<uint32_t> Sig;
static uint32_t lastFreq;

static Sig run(const state_t &want, const state_t &prev) {
  IRac ac(4);
  gCapture().clear();
  if (!ac.sendAc(want, &prev)) return {};
  lastFreq = gCapture().freq;
  return gCapture().t;
}
static void put(const Sig &s) {
  printf("|%u|", lastFreq);
  for (size_t i = 0; i < s.size(); i++) printf(i ? ",%u" : "%u", s[i]);
  printf("\n");
}
static bool lightIsState(decode_type_t p) {
  switch (p) {
    case GREE: case KELVINATOR: case TCL112AC: case TEKNOPOINT: case AIRTON:
    case LG: case LG2: case NEOCLIMA: case MIRAGE: case VESTEL_AC: return true;
    default: return false;
  }
}
int main() {
  struct M { opmode_t m; const char *n; } modes[] = {
    {opmode_t::kAuto, "auto"}, {opmode_t::kCool, "cool"}, {opmode_t::kHeat, "heat"},
    {opmode_t::kDry, "dry"}, {opmode_t::kFan, "fan"}};
  struct F { fanspeed_t f; const char *n; } fans[] = {
    {fanspeed_t::kAuto, "auto"}, {fanspeed_t::kMin, "min"}, {fanspeed_t::kLow, "low"},
    {fanspeed_t::kMedium, "medium"}, {fanspeed_t::kHigh, "high"}, {fanspeed_t::kMax, "max"}};
  for (int p = 1; p <= kLastDecodeType; p++) {
    decode_type_t proto = (decode_type_t)p;
    if (!IRac::isProtocolSupported(proto)) continue;
    std::vector<Sig> seen;
    for (int model = 0; model <= 6; model++) {
      state_t b;
      IRac::initState(&b);
      b.protocol = proto; b.model = model; b.power = true; b.mode = opmode_t::kCool;
      b.celsius = true; b.degrees = 24; b.fanspeed = fanspeed_t::kAuto;
      b.swingv = swingv_t::kOff; b.swingh = stdAc::swingh_t::kOff;
      b.light = lightIsState(proto); b.sleep = -1; b.clock = -1;
      Sig base = run(b, b);
      if (base.empty()) continue;
      state_t h = b; h.mode = opmode_t::kHeat; h.degrees = 27; h.fanspeed = fanspeed_t::kHigh;
      state_t w = b; w.swingv = swingv_t::kAuto;
      state_t off = b; off.power = false;
      // Моделите, които дават същите сигнали, се пропускат.
      Sig id = base;
      for (const Sig &s : {run(h, h), run(w, w), run(w, b), run(off, b)}) { id.push_back(0); id.insert(id.end(), s.begin(), s.end()); }
      bool dup = false;
      for (auto &s : seen) if (s == id) dup = true;
      if (dup) continue;
      seen.push_back(id);
      printf("T|%s|%d\n", typeToString(proto).c_str(), model);
      Sig o = run(off, b);
      printf("X|off"); put(o);
      state_t wasOff = b; wasOff.power = false;
      Sig on = run(b, wasOff);
      if (on != base) { printf("X|on"); put(on); }
      auto extra = [&](const char *name, std::function<void(state_t &)> f) {
        state_t s = b; f(s);
        Sig r = run(s, b);
        if (r == base || r.size() <= base.size()) return;
        size_t d = r.size() - base.size();
        if (Sig(r.begin(), r.begin() + base.size() - 1) == Sig(base.begin(), base.end() - 1)) {
          printf("X|%s", name); put(Sig(r.end() - d, r.end()));
        }
      };
      bool swingState = run(w, w) != base;
      if (!swingState) extra("swing", [](state_t &s) { s.swingv = swingv_t::kAuto; });
      extra("turbo", [](state_t &s) { s.turbo = true; });
      extra("quiet", [](state_t &s) { s.quiet = true; });
      extra("light", [](state_t &s) { s.light = !s.light; });
      extra("sleep", [](state_t &s) { s.sleep = 0; });
      extra("clean", [](state_t &s) { s.clean = true; });
      for (int sw = 0; sw <= (swingState ? 1 : 0); sw++)
        for (auto &m : modes) for (int t = 16; t <= 32; t++) for (auto &f : fans) {
          state_t s = b; s.mode = m.m; s.degrees = t; s.fanspeed = f.f;
          s.swingv = sw ? swingv_t::kAuto : swingv_t::kOff;
          Sig r = run(s, s);
          if (r.empty()) continue;
          printf("S|%s|%d|%s|%s", m.n, t, f.n, sw ? "on" : "off"); put(r);
        }
    }
  }
}
