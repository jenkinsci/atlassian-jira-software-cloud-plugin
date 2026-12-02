package com.atlassian.jira.cloud.jenkins.buildinfo.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.atlassian.jira.cloud.jenkins.buildinfo.client.model.Builds;
import com.atlassian.jira.cloud.jenkins.deploymentinfo.client.model.State;
import com.google.common.collect.ImmutableSet;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import jenkins.branch.BranchSource;
import jenkins.plugins.git.GitSCMSource;
import jenkins.plugins.git.traits.BranchDiscoveryTrait;
import org.jenkinsci.plugins.displayurlapi.DisplayURLProvider;
import org.jenkinsci.plugins.workflow.job.WorkflowJob;
import org.jenkinsci.plugins.workflow.job.WorkflowRun;
import org.jenkinsci.plugins.workflow.multibranch.WorkflowMultiBranchProject;
import org.jenkinsci.plugins.workflow.support.steps.build.RunWrapper;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.jvnet.hudson.test.JenkinsRule;

public class BuildPayloadBuilderMultibranchTest {

    @Rule public JenkinsRule jenkinsRule = new JenkinsRule();

    @Rule public TemporaryFolder tempRepo = new TemporaryFolder();

    @Test
    public void testMultibranchBuildUrlEncodesSlashInBranchName() throws Exception {
        File repoDir = tempRepo.newFolder("repo");
        runGit(repoDir, "init");
        runGit(repoDir, "config", "user.email", "dev@example.com");
        runGit(repoDir, "config", "user.name", "Dev");
        Files.write(
                repoDir.toPath().resolve("Jenkinsfile"),
                "node { echo 'hello' }".getBytes(StandardCharsets.UTF_8));
        runGit(repoDir, "add", "Jenkinsfile");
        runGit(repoDir, "commit", "-m", "init");
        runGit(repoDir, "checkout", "-b", "bugfix/PROJ-123");

        WorkflowMultiBranchProject mp =
                jenkinsRule.createProject(WorkflowMultiBranchProject.class, "multibranch-repo");
        GitSCMSource scmSource = new GitSCMSource(repoDir.getAbsolutePath());
        scmSource.setId("local-git");
        scmSource.setTraits(Collections.singletonList(new BranchDiscoveryTrait()));
        mp.getSourcesList().add(new BranchSource(scmSource));
        mp.scheduleBuild2(0).getFuture().get();
        jenkinsRule.waitUntilNoActivity();

        WorkflowJob branchJob = mp.getItem("bugfix%2FPROJ-123");
        assertThat(branchJob).isNotNull();
        WorkflowRun run = jenkinsRule.buildAndAssertSuccess(branchJob);

        RunWrapper runWrapper = new RunWrapper(run, true);
        Builds payload =
                BuildPayloadBuilder.getBuildPayload(
                        State.SUCCESSFUL, runWrapper, ImmutableSet.of("PROJ-123"));

        String buildUrl = payload.getBuild().getUrl();
        assertThat(buildUrl).isEqualTo(DisplayURLProvider.get().getRunURL(run));
        assertThat(buildUrl).contains("bugfix%252FPROJ-123");
        assertThat(buildUrl).doesNotContain("/job/bugfix/PROJ-123/");
    }

    private static void runGit(final File dir, final String... args) throws Exception {
        String[] cmd = new String[args.length + 1];
        cmd[0] = "git";
        System.arraycopy(args, 0, cmd, 1, args.length);
        Process process = new ProcessBuilder(Arrays.asList(cmd)).directory(dir).start();
        assertThat(process.waitFor()).isZero();
    }
}
