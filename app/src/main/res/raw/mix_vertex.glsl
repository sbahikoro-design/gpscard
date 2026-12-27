attribute vec4 aPosition;
attribute vec4 aTextureCoord;
varying vec2 vCoord;
void main() {
  gl_Position = aPosition;
  vCoord = aTextureCoord.xy;
}
