package com.manglish.app.domain.engine

import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier

interface ConversionEngine {
    val tier: EngineTier
    suspend fun convert(request: ConversionRequest): ConversionResult
}
