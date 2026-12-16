---
navigation:
  title: Port, Jobs & Algorithm Selection
  icon: ae2lt:tianshu_supercomputer_port
  parent: tianshu/tianshu-index.md
  position: 30
item_ids:
  - ae2lt:tianshu_supercomputer_controller
  - ae2lt:tianshu_supercomputer_port
---

# Port, Jobs & Algorithm Selection

<ItemGrid>
  <ItemIcon id="ae2lt:tianshu_supercomputer_controller" />
  <ItemIcon id="ae2lt:tianshu_supercomputer_port" />
</ItemGrid>

## Port Connection & Online Checks

* **ME Connection**: Once formed, the **Tianshu Supercomputer Port** connects on all six faces using **1 channel**. Idle power depends on the Main Core (Baseline 256 AE/t, Quantum 8,192 AE/t, Overload 262,144 AE/t, Multidimensional 8 AE/t).
* **Readiness Checklist**: If jobs fail to start or terminals cannot detect the supercomputer, verify in order:
  1. The Controller reports the structure as formed.
  2. The Port is connected to the ME grid with an active channel and sufficient AE power.
  3. Every chunk spanned by the 7×7×7 multiblock is loaded.
* **Disconnect Recovery**: Unloading part of the structure or breaking a block pauses job entry; saved in-progress jobs resume once the multiblock reconnects.

## CPU Algorithm Selection & Priority

The **Tianshu Supercomputer Controller** UI exposes **CPU Algorithm Selection** on the left toolbar and **CPU Priority** in the top-right corner:

* **Planning Phase**: Clicking **CPU Algorithm Selection** opens the algorithm menu to inspect or switch planning engines and set algorithm priority. Controllers default to the **Thunderbolt Planner** at priority `0`, and the Port mirrors the Controller's saved configuration. With compatible NeoECOAE installed, choose **ECO Planner** for ordinary orders; this does not enable the Thunderbolt big-order backend.
* **Execution Phase**: Algorithm selection only affects **pre-submission planning**; once a job starts, execution is governed by the supercomputer's shared storage pool, per-tick dispatch cap, and per-job copy budget.
* **CPU Priority**: Determines selection order when multiple crafting CPUs share the same ME network.

## Order Priority (experimental)

Use **Order Priority** on the left toolbar of the crafting confirmation screen to enter a signed integer for this order. Manual requests default to `10`. Crafting cards and other automated requests inherit the requesting machine’s priority, or `0` if unavailable. Stock maintenance runs at `-10`.

When ordinary and multidimensional Tianshu orders on the same ME network need the same pattern provider, higher values go first. This includes intermediate crafting steps. Ties keep the existing scheduling order. Lower-priority orders can still use other providers.

Orders yield when they lack materials or power, are paused, only await outputs, or have used up their dispatch budget for this tick. If a provider rejects a recipe, other orders can still try to send their inputs. Materials already sent stay in the machine. For example, if a manual order for B needs A, stock maintenance can resume making A as soon as the last required batch of A has been dispatched, even while B is still in progress.

## Concurrent Jobs & Storage Reservation

* Multiple jobs run concurrently on one Tianshu Supercomputer. Each accepted job reserves the crafting storage required by its plan and releases it upon completion or cancellation.
* Active jobs share the global per-tick successful dispatch cap while tracking individual per-job copy budgets.

## Experimental Dispatch & Auto-Loop

* **Global Adaptive Doubling (experimental)**: Toggled on the Controller toolbar. Enables dynamic batch sizing for **ordinary pattern providers** dispatched by this Tianshu (Overloaded Pattern Providers keep their own toggle; blocking or crafting-lock modes fall back to single copies).
* **Auto-Loop (experimental)**: Toggled on the crafting confirmation screen to plan growing loops directly from ordinary patterns without pre-encoding closed-loop patterns. Startup seeds can be managed **smartly** or capped manually (`1–32767×`) and are returned upon completion. Cancelling a job preserves the seed-return step by default (cancel again to force-stop); storing seeds in a Tianshu Seed Storage and ensuring reliable output return is recommended.
