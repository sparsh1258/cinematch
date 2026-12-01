package com.cinematch.web;

import com.cinematch.recommender.HybridRecommender;
import com.cinematch.recommender.RecommendationEngine;
import com.cinematch.recommender.eval.EvaluationReport;
import com.cinematch.service.LabService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The Model Lab: what the models learned, and how well each strategy performs offline. */
@Controller
public class LabController {

    private final RecommendationEngine engine;
    private final LabService lab;

    public LabController(RecommendationEngine engine, LabService lab) {
        this.engine = engine;
        this.lab = lab;
    }

    @GetMapping("/lab")
    public String lab(Model model) {
        model.addAttribute("stats", engine.stats());
        model.addAttribute("settings", engine.settings());
        model.addAttribute("strategies", HybridRecommender.Strategy.values());
        EvaluationReport report = lab.lastReport().orElse(null);
        model.addAttribute("report", report);
        if (report != null) {
            model.addAttribute("maxNdcg", Math.max(1e-9, report.results().stream().mapToDouble(EvaluationReport.StrategyResult::ndcg).max().orElse(1)));
            model.addAttribute("maxPrecision", Math.max(1e-9, report.results().stream().mapToDouble(EvaluationReport.StrategyResult::precision).max().orElse(1)));
            model.addAttribute("maxRecall", Math.max(1e-9, report.results().stream().mapToDouble(EvaluationReport.StrategyResult::recall).max().orElse(1)));
        }
        return "lab";
    }

    @PostMapping("/lab/evaluate")
    public String evaluate(RedirectAttributes redirect) {
        try {
            EvaluationReport report = lab.runEvaluation();
            redirect.addFlashAttribute("message", "Evaluated " + report.evaluatedUsers() + " users in " + report.millis() + " ms.");
        } catch (IllegalStateException e) {
            redirect.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/lab#results";
    }

    @PostMapping("/lab/retrain")
    public String retrain(RedirectAttributes redirect) {
        engine.retrain();
        redirect.addFlashAttribute("message", "Models retrained with the latest ratings.");
        return "redirect:/lab";
    }
}
