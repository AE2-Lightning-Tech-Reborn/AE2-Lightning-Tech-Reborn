/**
 * Public integration API of AE2LT's time-wheel crafting CPU.
 *
 * <p>It provides job lifecycle callbacks, persistent per-job attachments, a whole-batch fast
 * path, provider dispatch policies, and claiming outputs whose exact key differs from the planned
 * one.</p>
 *
 * <pre>{@code
 * TimeWheelCraftingApi.registerListener(new MyListener());
 * TimeWheelCraftingApi.registerJobAttachment(MY_ID, MyAttachment::new);
 * TimeWheelCraftingApi.registerFastPath(MyMachine.class, MyFastPath::new);
 * TimeWheelCraftingApi.registerDispatchPolicy((job, provider) -> ...);
 * // When an output with execution-time components reaches the network:
 * long taken = TimeWheelCraftingApi.claimOutput(job.cpu(), job.craftingJobId(), planned, actual, n,
 *         Actionable.MODULATE);
 * }</pre>
 *
 * <p>All callbacks run on the server thread. Check for this package with
 * {@code Class.forName} before registering; AE2LT releases before it was added do not have it.</p>
 */
package com.moakiee.ae2lt.api.crafting.timewheel;
