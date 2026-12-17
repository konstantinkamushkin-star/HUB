package com.divehub.app.services

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect

/**
 * Per-pixel Bech + magenta fold — same 8-bit math as UVM `apply_bech_matrix_bgr`.
 */
@UnstableApi
class BechColorGlEffect(
    private val f0: Float,
    private val f1: Float,
    private val f2: Float,
    private val f4: Float,
    private val f6: Float,
    private val f9: Float,
    private val f12: Float,
    private val f14: Float,
) : GlEffect {
    constructor(matrix: DoubleArray) : this(
        matrix[0].toFloat(),
        matrix[1].toFloat(),
        matrix[2].toFloat(),
        matrix[4].toFloat(),
        matrix[6].toFloat(),
        matrix[9].toFloat(),
        matrix[12].toFloat(),
        matrix[14].toFloat(),
    )

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram {
        if (useHdr) {
            throw VideoFrameProcessingException("Bech color effect does not support HDR")
        }
        return BechColorShaderProgram(f0, f1, f2, f4, f6, f9, f12, f14)
    }
}

@UnstableApi
private class BechColorShaderProgram(
    private val f0: Float,
    private val f1: Float,
    private val f2: Float,
    private val f4: Float,
    private val f6: Float,
    private val f9: Float,
    private val f12: Float,
    private val f14: Float,
) : BaseGlShaderProgram(/* useHighPrecisionColorComponents = */ false, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram = GlProgram(VERTEX, FRAGMENT).apply {
        setBufferAttribute(
            "aFramePosition",
            GlUtil.getNormalizedCoordinateBounds(),
            GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
        )
        val identity = GlUtil.create4x4IdentityMatrix()
        setFloatsUniform("uTransformationMatrix", identity)
        setFloatsUniform("uTexTransformationMatrix", identity)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size = Size(inputWidth, inputHeight)

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex = */ 0)
            glProgram.setFloatsUniform("uBech0", floatArrayOf(f0, f1, f2, f4))
            glProgram.setFloatsUniform("uBech1", floatArrayOf(f6, f9, f12, f14))
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first = */ 0, /* count = */ 4)
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private companion object {
        const val VERTEX = """
#version 100
attribute vec4 aFramePosition;
uniform mat4 uTransformationMatrix;
uniform mat4 uTexTransformationMatrix;
varying vec2 vTexSamplingCoord;
void main() {
  gl_Position = uTransformationMatrix * aFramePosition;
  vec4 texturePosition = vec4(aFramePosition.x * 0.5 + 0.5,
      aFramePosition.y * 0.5 + 0.5, 0.0, 1.0);
  vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
}
"""

        const val FRAGMENT = """
#version 100
precision highp float;
varying vec2 vTexSamplingCoord;
uniform sampler2D uTexSampler;
uniform vec4 uBech0;
uniform vec4 uBech1;
void main() {
  vec4 s = texture2D(uTexSampler, vTexSamplingCoord);
  float r = s.r * 255.0;
  float g = s.g * 255.0;
  float b = s.b * 255.0;
  float nr = clamp(r * uBech0.x + g * uBech0.y + b * uBech0.z + uBech0.w * 255.0, 0.0, 255.0);
  float ng = clamp(g * uBech1.x + uBech1.y * 255.0, 0.0, 255.0);
  float nb = clamp(b * uBech1.z + uBech1.w * 255.0, 0.0, 255.0);
  float mag = min(nr, nb) - ng;
  if (mag > 6.0) {
    float w = clamp((mag - 6.0) / 18.0, 0.0, 1.0);
    float magW = mag * w;
    nr = max(0.0, nr - magW);
    ng = min(255.0, ng + magW * 0.45);
  }
  gl_FragColor = vec4(nr / 255.0, ng / 255.0, nb / 255.0, s.a);
}
"""
    }
}
