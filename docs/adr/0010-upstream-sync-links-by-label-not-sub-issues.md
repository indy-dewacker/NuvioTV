# Upstream-sync tickets link to their hub by label and text, not sub-issues

Each ticket the `/upstream-sync` skill files carries the `upstream-sync` label and starts with the line `Part of #<n>`, where `<n>` is the hub issue. Native GitHub sub-issues cap at 100 per parent, and about 30 upstream commits a day would pass that within months.

Rejected: native sub-issues of the hub: the 100-child cap would break the pipeline once the hub filled, and a rollover scheme (a new hub per batch) costs more than a label and a text line.
