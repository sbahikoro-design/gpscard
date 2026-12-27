#extension GL_OES_EGL_image_external : require
precision highp float;
uniform sampler2D uBase;
uniform samplerExternalOES uSpot;
uniform samplerExternalOES uOver;
uniform mat4 uSpotM;
uniform mat4 uOverM;
uniform float uSpotOn;
uniform vec2 uFit;
varying vec2 vCoord;
void main() {
  vec3 c = texture2D(uBase, vCoord).rgb;
  if (uSpotOn > 0.0) {
    vec2 q = (vCoord - 0.5) * uFit + 0.5;
    vec3 s = vec3(0.0);
    if (q.x >= 0.0 && q.x <= 1.0 && q.y >= 0.0 && q.y <= 1.0) s = texture2D(uSpot, (uSpotM * vec4(q, 0.0, 1.0)).xy).rgb;
    c = mix(c, s, uSpotOn);
  }
  vec4 o = texture2D(uOver, (uOverM * vec4(vCoord, 0.0, 1.0)).xy);
  gl_FragColor = vec4(c * (1.0 - o.a) + o.rgb, 1.0);
}
