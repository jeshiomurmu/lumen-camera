// Portrait depth effect: blurs the background of a photo using a subject mask from the
// segmentation model.
//
//  1. The low-resolution mask is upsampled and refined with a guided filter on the photo's
//     own luma, so the cut follows real edges (hair, shoulders) instead of the model's blocks.
//  2. The background is blurred in linear light at reduced resolution with a *normalised*
//     convolution: subject pixels are excluded from the blur, so the subject's colour never
//     bleeds into the background as a halo, and highlights bloom like real lens bokeh.
//  3. Composite at full resolution: sharp subject over the blurred background.
#include <algorithm>
#include <cmath>
#include <cstring>
#include <vector>

#include "common.h"
#include "lumen_core.h"

namespace lumen {
namespace {

struct PPlane {
  int w = 0, h = 0;
  std::vector<float> v;
  void resize(int W, int H, float fill = 0.f) { w = W; h = H; v.assign(size_t(W) * H, fill); }
  float& at(int x, int y) { return v[size_t(y) * w + x]; }
  float at(int x, int y) const { return v[size_t(y) * w + x]; }
  float sample(float x, float y) const {  // bilinear, edge clamped
    x = clampf(x, 0.f, float(w - 1));
    y = clampf(y, 0.f, float(h - 1));
    int x0 = int(x), y0 = int(y);
    int x1 = std::min(x0 + 1, w - 1), y1 = std::min(y0 + 1, h - 1);
    float ax = x - x0, ay = y - y0;
    float a = at(x0, y0) * (1 - ax) + at(x1, y0) * ax;
    float b = at(x0, y1) * (1 - ax) + at(x1, y1) * ax;
    return a * (1 - ay) + b * ay;
  }
};

// Separable box filter (radius r) with edge clamping; O(1) per pixel.
void box(const PPlane& s, PPlane& d, int r) {
  if (r <= 0) { d = s; return; }
  PPlane t;
  t.resize(s.w, s.h);
  d.resize(s.w, s.h);
  const float inv = 1.f / float(2 * r + 1);
  parallel_for(s.h, [&](int y0, int y1) {
    for (int y = y0; y < y1; ++y) {
      const float* in = &s.v[size_t(y) * s.w];
      float* out = &t.v[size_t(y) * s.w];
      float acc = 0;
      for (int k = -r; k <= r; ++k) acc += in[std::clamp(k, 0, s.w - 1)];
      for (int x = 0; x < s.w; ++x) {
        out[x] = acc * inv;
        acc += in[std::min(x + r + 1, s.w - 1)] - in[std::max(x - r, 0)];
      }
    }
  }, 16);
  parallel_for(s.w, [&](int x0, int x1) {
    std::vector<float> col(size_t(s.h));
    for (int x = x0; x < x1; ++x) {
      float acc = 0;
      for (int k = -r; k <= r; ++k) acc += t.v[size_t(std::clamp(k, 0, s.h - 1)) * s.w + x];
      for (int y = 0; y < s.h; ++y) {
        col[y] = acc * inv;
        acc += t.v[size_t(std::min(y + r + 1, s.h - 1)) * s.w + x] - t.v[size_t(std::max(y - r, 0)) * s.w + x];
      }
      for (int y = 0; y < s.h; ++y) d.v[size_t(y) * s.w + x] = col[y];
    }
  }, 16);
}

// He et al. guided filter: q = a*I + b, edge-preserving smoothing of p guided by I.
void guided(const PPlane& I, const PPlane& p, PPlane& q, int r, float eps) {
  PPlane mI, mp, mIp, mII, ip, ii;
  ip.resize(I.w, I.h);
  ii.resize(I.w, I.h);
  for (size_t i = 0; i < I.v.size(); ++i) { ip.v[i] = I.v[i] * p.v[i]; ii.v[i] = I.v[i] * I.v[i]; }
  box(I, mI, r); box(p, mp, r); box(ip, mIp, r); box(ii, mII, r);
  PPlane a, b;
  a.resize(I.w, I.h);
  b.resize(I.w, I.h);
  for (size_t i = 0; i < I.v.size(); ++i) {
    float cov = mIp.v[i] - mI.v[i] * mp.v[i];
    float var = mII.v[i] - mI.v[i] * mI.v[i];
    a.v[i] = cov / (var + eps);
    b.v[i] = mp.v[i] - a.v[i] * mI.v[i];
  }
  PPlane ma, mb;
  box(a, ma, r); box(b, mb, r);
  q.resize(I.w, I.h);
  for (size_t i = 0; i < I.v.size(); ++i) q.v[i] = clampf(ma.v[i] * I.v[i] + mb.v[i], 0.f, 1.f);
}

float srgb_to_lin(float c) { return c <= 0.04045f ? c / 12.92f : std::pow((c + 0.055f) / 1.055f, 2.4f); }
float lin_to_srgb(float c) {
  c = clampf(c, 0.f, 1.f);
  return c <= 0.0031308f ? c * 12.92f : 1.055f * std::pow(c, 1.f / 2.4f) - 0.055f;
}

}  // namespace
}  // namespace lumen

using namespace lumen;

extern "C" int32_t lumen_portrait(uint8_t* rgba, int32_t width, int32_t height, int32_t stride, const uint8_t* mask,
                                  int32_t mask_w, int32_t mask_h, float blur_radius, LumenPortraitStats* stats) {
  if (!rgba || !mask || width < 16 || height < 16 || mask_w < 4 || mask_h < 4 || stride < width * 4) return LUMEN_ERR_INVALID_ARG;
  const int W = width, H = height;

  // working resolution for mask refinement and blur (long side ~1024 / ~640)
  const int longSide = std::max(W, H);
  const int ds = std::max(1, longSide / 1024);  // refinement scale
  const int RW = W / ds, RH = H / ds;
  const int bs = std::max(1, longSide / 640);  // blur scale
  const int BW = W / bs, BH = H / bs;

  static float lut[256];
  static uint8_t outLut[4097];
  static bool lutReady = false;
  if (!lutReady) {
    for (int i = 0; i < 256; ++i) lut[i] = srgb_to_lin(i / 255.f);
    for (int i = 0; i <= 4096; ++i) outLut[i] = uint8_t(lin_to_srgb(i / 4096.f) * 255.f + 0.5f);
    lutReady = true;
  }
  auto enc = [&](float v) { return outLut[int(clampf(v, 0.f, 1.f) * 4096.f + 0.5f)]; };

  // ---- 1) mask at refinement resolution, guided by luma
  PPlane guide, coarse, refined;
  guide.resize(RW, RH);
  coarse.resize(RW, RH);
  parallel_for(RH, [&](int y0, int y1) {
    for (int y = y0; y < y1; ++y)
      for (int x = 0; x < RW; ++x) {
        float acc = 0;
        for (int j = 0; j < ds; ++j) {
          const uint8_t* row = rgba + size_t(y * ds + j) * stride;
          for (int i = 0; i < ds; ++i) {
            const uint8_t* p = row + size_t(x * ds + i) * 4;
            acc += 0.299f * p[0] + 0.587f * p[1] + 0.114f * p[2];
          }
        }
        guide.at(x, y) = acc / (255.f * ds * ds);
        // mask sample at pixel centre
        float mx = (x + 0.5f) * mask_w / RW - 0.5f, my = (y + 0.5f) * mask_h / RH - 0.5f;
        mx = clampf(mx, 0.f, float(mask_w - 1));
        my = clampf(my, 0.f, float(mask_h - 1));
        int x0 = int(mx), y0i = int(my);
        int x1 = std::min(x0 + 1, mask_w - 1), y1i = std::min(y0i + 1, mask_h - 1);
        float ax = mx - x0, ay = my - y0i;
        float a = mask[size_t(y0i) * mask_w + x0] * (1 - ax) + mask[size_t(y0i) * mask_w + x1] * ax;
        float b = mask[size_t(y1i) * mask_w + x0] * (1 - ax) + mask[size_t(y1i) * mask_w + x1] * ax;
        coarse.at(x, y) = (a * (1 - ay) + b * ay) / 255.f;
      }
  }, 8);
  const int gr = std::max(2, std::max(RW, RH) / 128);
  guided(guide, coarse, refined, gr, 1e-3f);
  // sharpen the transition a little (the guided filter leaves soft ramps)
  double coverage = 0;
  for (float& v : refined.v) {
    float t = clampf((v - 0.3f) / 0.4f, 0.f, 1.f);
    v = t * t * (3.f - 2.f * t);
    coverage += v;
  }
  coverage /= double(refined.v.size());

  // ---- 2) background blur at blur resolution, linear light, subject excluded
  PPlane R, G, B, Wt;
  R.resize(BW, BH); G.resize(BW, BH); B.resize(BW, BH); Wt.resize(BW, BH);
  parallel_for(BH, [&](int y0, int y1) {
    for (int y = y0; y < y1; ++y)
      for (int x = 0; x < BW; ++x) {
        float r = 0, g = 0, b = 0;
        for (int j = 0; j < bs; ++j) {
          const uint8_t* row = rgba + size_t(y * bs + j) * stride;
          for (int i = 0; i < bs; ++i) {
            const uint8_t* p = row + size_t(x * bs + i) * 4;
            r += lut[p[0]]; g += lut[p[1]]; b += lut[p[2]];
          }
        }
        const float n = 1.f / float(bs * bs);
        float m = refined.sample((x + 0.5f) * RW / BW - 0.5f, (y + 0.5f) * RH / BH - 0.5f);
        float w = 1.f - m;
        w = w * w;  // only clear background feeds the blur
        R.at(x, y) = r * n * w; G.at(x, y) = g * n * w; B.at(x, y) = b * n * w; Wt.at(x, y) = w;
      }
  }, 8);
  // three box passes ~ gaussian; radius in blur-resolution pixels
  const float rad = std::max(1.f, blur_radius / bs);
  const int r1 = std::max(1, int(std::lround(rad * 0.58f)));
  auto blur3 = [&](PPlane& p) {
    PPlane t;
    box(p, t, r1); box(t, p, r1); box(p, t, r1); p = t;
  };
  blur3(R); blur3(G); blur3(B); blur3(Wt);
  for (size_t i = 0; i < R.v.size(); ++i) {
    float w = Wt.v[i];
    if (w > 1e-4f) { R.v[i] /= w; G.v[i] /= w; B.v[i] /= w; }
  }
  // fill places with no background nearby (large subjects) by blurring once more without weights
  {
    PPlane fr = R, fg = G, fb = B;
    box(R, fr, r1 * 2); box(G, fg, r1 * 2); box(B, fb, r1 * 2);
    for (size_t i = 0; i < R.v.size(); ++i)
      if (Wt.v[i] <= 1e-4f) { R.v[i] = fr.v[i]; G.v[i] = fg.v[i]; B.v[i] = fb.v[i]; }
  }

  // ---- 3) composite at full resolution
  parallel_for(H, [&](int y0, int y1) {
    for (int y = y0; y < y1; ++y) {
      uint8_t* row = rgba + size_t(y) * stride;
      const float ry = (y + 0.5f) * RH / H - 0.5f, by = (y + 0.5f) * BH / H - 0.5f;
      for (int x = 0; x < W; ++x) {
        float m = refined.sample((x + 0.5f) * RW / W - 0.5f, ry);
        if (m >= 0.999f) continue;
        const float bx = (x + 0.5f) * BW / W - 0.5f;
        uint8_t* p = row + size_t(x) * 4;
        float br = R.sample(bx, by), bg = G.sample(bx, by), bb = B.sample(bx, by);
        p[0] = enc(lut[p[0]] * m + br * (1 - m));
        p[1] = enc(lut[p[1]] * m + bg * (1 - m));
        p[2] = enc(lut[p[2]] * m + bb * (1 - m));
      }
    }
  }, 16);

  if (stats) stats->subject_coverage = float(coverage);
  return LUMEN_OK;
}
