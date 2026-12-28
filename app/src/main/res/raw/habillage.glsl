#extension GL_OES_EGL_image_external : require
precision highp float;
uniform samplerExternalOES uTex;
uniform mat4 uM;
varying vec2 vCoord;
void main() { gl_FragColor = texture2D(uTex, (uM * vec4(vCoord, 0.0, 1.0)).xy); }
