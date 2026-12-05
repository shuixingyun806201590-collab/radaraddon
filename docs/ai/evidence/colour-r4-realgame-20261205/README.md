# R4 实机证据

结论、版本和限制见[复测记录](../../tasks/2026-12-05-colour-r4-realgame-data.md)。

每个base/new目录包含该轮原始JFR、CSV与日志。`manifest.json`的runs[label].raw提供原相对路径、原始字节数、原始SHA256和gzip文件路径；files提供归档文件SHA256。

复核方法：逐文件验证files哈希；按raw中的archive解压，核对原始SHA256和字节数，按raw键恢复原目录结构（例如game/config/immediatelyfast.json）。把同组settings.json复制到恢复目录，再用render_retest_analysis.py和render_retest_compare.py依次传入恢复目录，重算结果。JFR可直接用JDK21工具读取。统计探针和源版本保持不变。

`base3-exit-threads.txt.gz`记录退出阻塞；`partial-results.json`保留五轮统计和base3退出状态；`stop-after-current.request`记录阻止后续自动启动。这里没有new3和额外分配诊断，不应补零。
