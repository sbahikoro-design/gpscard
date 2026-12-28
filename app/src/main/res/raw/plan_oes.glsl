#extension GL_OES_EGL_image_external : require
precision highp float;
uniform samplerExternalOES uTex;
uniform mat4 uM;
uniform float uA;
uniform vec2 uFit;
varying vec2 vCoord;
void main() {
  vec2 q = (vCoord - 0.5) * uFit + 0.5;
  vec3 c = vec3(0.0);
  if (q.x >= 0.0 && q.x <= 1.0 && q.y >= 0.0 && q.y <= 1.0) c = texture2D(uTex, (uM * vec4(q, 0.0, 1.0)).xy).rgb;
  gl_FragColor = vec4(c * uA, uA);
}
