#version 300 es
precision highp float; uniform sampler2D uSrc; uniform vec2 uDst; uniform float uP, uStyle; out vec4 o;
float hash(vec2 p){ p = fract(p*vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x*p.y); }
float vn(vec2 p){ vec2 i = floor(p), f = fract(p), u = f*f*(3. - 2.*f); return mix(mix(hash(i), hash(i + vec2(1., 0.)), u.x), mix(hash(i + vec2(0., 1.)), hash(i + vec2(1., 1.)), u.x), u.y); }
float fbm(vec2 p){ float s = 0., a = .5; for (int i = 0; i < 4; i++) { s += a*vn(p); p = p*2.03 + 17.1; a *= .5; } return s/.9375; }
void main(){ vec2 uv = gl_FragCoord.xy/uDst, q = uv*vec2(uDst.x/uDst.y, 1.); float r;
  if (uStyle < 1.5) r = uP;
  else if (uStyle < 2.5) { float e = uP*1.68 - .34; r = 1. - smoothstep(e - .22, e + .22, uv.x + .24*(fbm(q*vec2(2.5, 5.)) - .5)); }
  else r = smoothstep(-.08, .08, uP*1.2 - .1 - clamp((fbm(q*3.5) - .5)*2.5 + .5, 0., 1.));   // fbm spread to ~0..1, so patches open evenly through the run
  o = vec4(texture(uSrc, uv).rgb, 1. - r); }