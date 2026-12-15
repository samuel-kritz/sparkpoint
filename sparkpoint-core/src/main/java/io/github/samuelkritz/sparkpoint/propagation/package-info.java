/**
 * Working out the whole chain at once: every rule on every node and route, then problems carried
 * downstream as delays, and a summary of how much of the chain is affected. Start at
 * {@link io.github.samuelkritz.sparkpoint.propagation.ChainEvaluator}.
 */
package io.github.samuelkritz.sparkpoint.propagation;
