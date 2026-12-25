package com.rollinkxx.velum

/**
 * Menandai tes instrumented yang memakai jaringan Cloudflare nyata (registrasi WARP).
 *
 * Suite instrumented umum mengecualikan anotasi ini lewat
 * `-Pandroid.testInstrumentationRunnerArguments.notAnnotation=com.rollinkxx.velum.RealNetwork`
 * agar tidak terjadi registrasi ganda; workflow khusus (vpn-integration, vpn-conditions)
 * memilih kelasnya secara eksplisit.
 */
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class RealNetwork
