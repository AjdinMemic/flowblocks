#!/bin/sh
# Resets the demo state: deletes results and restores the example workflows and My Blocks.
# Run in the flowblocks folder: ./demo-reset.sh   (restart the server afterwards)
set -e
cd "$(dirname "$0")"
rm -rf out
mkdir -p workflows blocks
cp examples/*.json workflows/
cp examples/blocks/*.json blocks/
if [ -f demo-plugin/target/flowblocks-demo-plugin.jar ]; then cp demo-plugin/workflows/*.json workflows/; fi
echo "Demo state reset: out/ deleted, workflows and My Blocks restored. Restart the server."
