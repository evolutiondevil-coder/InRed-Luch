// Замества тестовия клас на IRremoteESP8266: записва излъченото в общ буфер,
// за да можем да уловим сигнала на всеки климатичен протокол.
#ifndef LACH_IRSEND_TEST_H_
#define LACH_IRSEND_TEST_H_
#include <cstdint>
#include <vector>
#include "IRrecv.h"
#include "IRsend.h"
#include "IRtimer.h"

struct Capture {
  std::vector<uint32_t> t;
  uint32_t freq = 0;
  void clear() { t.clear(); freq = 0; }
};
inline Capture &gCapture() { static Capture c; return c; }

class IRsendTest : public IRsend {
 public:
  decode_results capture;
  explicit IRsendTest(uint16_t x, bool i = false, bool j = true) : IRsend(x, i, j) {}
  void reset() {}
  void makeDecodeResult(uint16_t = 0) {}
  uint16_t mark(uint16_t usec) override {
    auto &c = gCapture();
    if (!c.freq) c.freq = _freq_unittest;
    if (c.t.size() & 1) c.t.back() += usec; else c.t.push_back(usec);
    return 0;
  }
  void space(uint32_t usec) override {
    auto &c = gCapture();
    if (c.t.empty()) return;
    if (c.t.size() & 1) c.t.push_back(usec); else c.t.back() += usec;
  }
};
#endif
