- Never call `read_file` on `.ico` (such as `favicon.ico`) or `.tga` binary files. Inspect their metadata via terminal (`file`, `ls`) or convert them to PNG first if visual inspection is needed.

