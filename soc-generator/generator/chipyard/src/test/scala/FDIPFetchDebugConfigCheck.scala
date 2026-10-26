package chipyard

import boom.fdip.common.{BoomCoreParams, BoomTileAttachParams, WithFDIPFetchBufferDebug}
import freechips.rocketchip.subsystem.{InSubsystem, TilesLocated}
import org.chipsalliance.cde.config.Config

/** Run with: sbt 'chipyard/Test/runMain chipyard.FDIPFetchDebugConfigCheck'. */
object FDIPFetchDebugConfigCheck {
  private def core(config: Config): BoomCoreParams = {
    val tiles = config.toInstance(TilesLocated(InSubsystem)).collect {
      case tp: BoomTileAttachParams => tp.tileParams.core
    }
    require(tiles.size == 1)
    tiles.head
  }

  def main(args: Array[String]): Unit = {
    require(BoomCoreParams().enableFetchBufferDebug)
    val normal = core(new FDIPMegaBoomV3Config)
    val disabled = core(new FDIPMegaBoomV3NoFetchDebugConfig)
    require(normal.enableFetchBufferDebug && !disabled.enableFetchBufferDebug)
    require(normal.copy(enableFetchBufferDebug = false) == disabled)
    require(disabled.bpd.phr.useFoldedHistory)
    require(core(new Config(new WithFDIPFetchBufferDebug(true) ++
      new FDIPMegaBoomV3NoFetchDebugConfig)).enableFetchBufferDebug)
    require(core(new FDIPMegaBoomV3CosimConfig).enableFetchBufferDebug)
    require(core(new FDIPMegaBoomV3CosimPerfDBConfig).enableFetchBufferDebug)
    for (invalid <- Seq(
      () => disabled.copy(trace = true),
      () => disabled.copy(enableCommitLogPrintf = true),
      () => disabled.copy(enableBranchPrintf = true))) {
      val rejected = try { invalid(); false } catch { case _: IllegalArgumentException => true }
      require(rejected, "Debug-dependent trace/logging must reject disabled debug payloads")
    }
    println("PASS: FDIP defaults, no-debug variant, override precedence, folded PHR and trace/logging guards")
  }
}
