package com.flowpilot.app.actions;

interface ICommandService {
    String run(String command) = 0;
    // Shizuku's reserved destroy transaction: without it the :command process never exits.
    void destroy() = 16777114;
}
