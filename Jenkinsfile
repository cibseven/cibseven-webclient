#!groovy

@Library('cib-pipeline-library') _

import de.cib.pipeline.library.Constants
import de.cib.pipeline.library.kubernetes.BuildPodCreator
import de.cib.pipeline.library.ConstantsInternal
import de.cib.pipeline.library.MavenProjectInformation
import groovy.transform.Field

@Field MavenProjectInformation mavenProjectInformation = null
@Field Map pipelineParams = [
    pom: ConstantsInternal.DEFAULT_MAVEN_POM_PATH,
    mvnContainerName: Constants.MAVEN_JDK_21_CONTAINER,
	office365WebhookId: Constants.OFFICE_365_CIBSEVEN_WEBHOOK_ID,
    primaryBranch: 'main',
    dependencyTrackSynchronous: true,
    uiParamPresets: [:],
    testMode: false,
    buildPodConfig: [
        (Constants.MAVEN_JDK_21_CONTAINER): [
            resources: [
                cpu: '4',
                memory: '10Gi',
                ephemeralStorage: '8Gi'
            ]
        ]
    ]
]

// npm dist-tag for each version marker in package.json. The first marker the version contains wins;
// a version without any of them is published under the default tag (latest).
// To give another prerelease type its own tag, add an entry, e.g. '-beta': 'beta' or '-rc': 'rc'.
@Field Map npmDistTagsByVersionMarker = [
    '-dev': 'dev',
    '-alpha': 'alpha',
]

@NonCPS
def npmDistTag(String packageVersion) {
    return npmDistTagsByVersionMarker.find { marker, tag -> packageVersion.contains(marker) }?.value ?: ''
}

// Shared function for npm package release
def npmReleasePackage(String packageDir, String npmrcFile) {
    // Read the version from package.json to pick the npm dist-tag
    def packageVersion = sh(
        script: "grep '\"version\"' ${packageDir}/package.json | cut -d'\"' -f4",
        returnStdout: true
    ).trim()
    def npmTag = npmDistTag(packageVersion)
    def mavenTagArg = npmTag ? "-Dnpm.publish.tag.arg=' --tag ${npmTag}'" : ""

    withEnv(["NPM_RC_FILE=${npmrcFile}"]) {
        // Only the .npmrc credential path is shell-expanded ($NPM_RC_FILE); it must never be
        // spliced in via Groovy string interpolation, or Jenkins can't mask it in the log.
        sh """
            # Copy the .npmrc file to the package directory
            echo "Copying .npmrc file to ${packageDir} directory..."
            cp "\$NPM_RC_FILE" "./${packageDir}/.npmrc"

            echo "Current package.json version:"
            grep '"version"' ${packageDir}/package.json

            echo "Running Maven to release the npm package..."
            mvn -T4 \\
                -Dbuild.number=${BUILD_NUMBER} \\
                -Drelease-npm-library=${packageDir} \\
                -Dskip.npm.version.update=true \\
                ${mavenTagArg} \\
                clean generate-resources
        """
    }
}

pipeline {
    agent {
        kubernetes {
            yaml BuildPodCreator.fromScratch(this, [nodepool: Constants.NODEPOOL_STABLE])
                    .withContainerFromName(pipelineParams.mvnContainerName, pipelineParams.buildPodConfig[pipelineParams.mvnContainerName])
                    .withHelm4Container()
                    .withNode24Container()
                    .withGitleaksContainer()
                    .asYaml()
            defaultContainer pipelineParams.mvnContainerName
        }
    }

    environment {
        // Give Maven enough heap for the WAR assembly under -T4 parallelism.
        // Default heap (~256m) OOMs while packaging the frontend bundle.
        MAVEN_OPTS = '-Xmx4g -Xms1g'
    }

    // Parameter that can be changed in the Jenkins UI
    parameters {
        booleanParam(
            name: 'VERIFY',
            defaultValue: true,
            description: '''Build and verify the project. This includes:
            - Build and test using "mvn verify" (all branches)
            - Run SonarQube Checks on primary branch
            - Run Dependency-Track upload on primary branch
            '''
        )
        booleanParam(
            name: 'RELEASE_BPM_SDK',
            defaultValue: false,
            description: 'Build and deploy bpm-sdk NPM package to artifacts.cibseven.org'
        )
        booleanParam(
            name: 'RELEASE_CIBSEVEN_COMPONENTS',
            defaultValue: false,
            description: '''Build and deploy cibseven-components NPM package to artifacts.cibseven.org
            - If not set, the package will only be released automatically on the primary branch when the version in package.json is a dev version and not yet published.
            '''
        )
        booleanParam(
            name: 'DEPLOY_TO_ARTIFACTS',
            defaultValue: false,
            description: 'Deploy artifacts to artifacts.cibseven.org'
        )
        booleanParam(
            name: 'DEPLOY_TO_MAVEN_CENTRAL',
            defaultValue: false,
            description: 'Deploy artifacts to Maven Central'
        )
        booleanParam(
			name: 'DEPLOY_ANY_BRANCH_TO_HARBOR',
			defaultValue: false,
			description: 'Deploy any branch to harbor'
		)
    }

    options {
        buildDiscarder(
            logRotator(
                // number of build logs to keep
                numToKeepStr:'5',
                // history to keep in days
                daysToKeepStr: '15',
                // artifacts are kept for days
                artifactDaysToKeepStr: '15',
                // number of builds have their artifacts kept
                artifactNumToKeepStr: '5'
            )
        )
        // Stop build after 240 minutes
        timeout(time: 240, unit: 'MINUTES')
        disableConcurrentBuilds()
    }

    stages {
        stage('Print Settings & Checkout') {
            steps {
                script {
                    printSettings()

                    def pom = readMavenPom file: pipelineParams.pom

                    // for overlays often no groupId is set as the parent groupId is used
                    def groupId = pom.groupId
                    if (groupId == null) {
                        groupId = pom.parent.groupId
                        echo "parent groupId is used"
                    }

                    mavenProjectInformation = new MavenProjectInformation(groupId, pom.artifactId, pom.version, pom.name, pom.description)

                    echo "Build Project: ${mavenProjectInformation.groupId}:${mavenProjectInformation.artifactId}, ${mavenProjectInformation.name} with version ${mavenProjectInformation.version}"

                    // Avoid Git "dubious ownership" error in checked out repository. Needed in
                    // build containers with newer Git versions. Originates from Jenkins running
                    // pipeline as root but repository being owned by user 1000. For more, see
                    // https://stackoverflow.com/questions/72978485/git-submodule-update-failed-with-fatal-detected-dubious-ownership-in-repositor
                    sh "git config --global --add safe.directory \$(pwd)"
                }
            }
        }

        stage('Analyze Repository') {
            steps {
                script {
                    def reportPath = "reports/gitleaks-report.sarif"
                    // create reports folder if it doesn't exist
                    sh "[ -d reports ] || mkdir reports"
                    container(Constants.GITLEAKS_CONTAINER) {
                        // Scan the folder for secrets, generate a SARIF report, and continue the build even if vulnerabilities are found
                        def exitCode = sh(returnStatus: true, script: "gitleaks dir --report-format sarif --report-path ${reportPath}")

                        if (exitCode == 0) {
                            echo 'No secrets detected by Gitleaks'
                        } else if (exitCode == 1) {
                            echo 'WARNING: Gitleaks detected potential secrets! This will lead to an `unstable` build, check the test result for details.'
                        } else {
                            echo "ERROR: Gitleaks encountered an error (exit code: ${exitCode}). Please check the logs."
                        }
                    }
                    // Publish Gitleaks report to Jenkins
                    recordIssues( tool: sarif(pattern: "**/${reportPath}"), sourceCodeRetention: 'LAST_BUILD', aggregatingResults: true, enabledForFailure: true, failOnError: false, ignoreQualityGate: false )
                }
            }
        }

        stage('Maven verify') {
            when {
                expression { params.VERIFY }
            }
            steps {
                script {
                    // Both of withMaven's publishers are off, because the steps below already
                    // cover what they do:
                    //   junitPublisher  - the explicit `junit` step archives the same surefire
                    //                     reports. With both on, every report was published twice
                    //                     and each test case appeared twice in the test report.
                    //   jacocoPublisher - drives the legacy JaCoCo plugin, which built a second
                    //                     coverage report out of the per-module jacoco.exec data.
                    //                     recordCoverage below supersedes it and reports the
                    //                     aggregate instead, so keeping it only produced two
                    //                     coverage widgets showing different percentages for the
                    //                     same code.
                    withMaven(options: [junitPublisher(disabled: true), jacocoPublisher(disabled: true)]) {
                        sh "mvn -T4 -Dbuild.number=${BUILD_NUMBER} clean verify"
                    }
                    if (!params.DEPLOY_TO_MAVEN_CENTRAL) {
                        junit allowEmptyResults: true, testResults: ConstantsInternal.MAVEN_TEST_RESULTS

                        // Show coverage in Jenkins UI.
                        //
                        // The JaCoCo side reads the aggregate report, not the per-module
                        // */target/site/jacoco/jacoco.xml reports. Both describe the same 8,728
                        // lines, but a per-module report only sees the coverage its own module's
                        // tests produce, so summing the five understates the result (39.4% vs
                        // 43.2% at the time of writing - cibseven-interfaces is largely covered
                        // by cibseven-webclient-core's tests, which the per-module view cannot
                        // credit). The aggregate is also the figure jacoco:check holds the global
                        // floor against, so the badge here and the gate agree.
                        //
                        // Keep this as ONE call: adding the per-module pattern back alongside the
                        // aggregate would report every class twice.
                        recordCoverage(
                            tools: [
                                [parser: 'COBERTURA', pattern: 'frontend/target/coverage/cobertura-coverage.xml'],
                                [parser: 'JACOCO', pattern: 'cibseven-coverage-aggregate/target/site/jacoco-aggregate/jacoco.xml']
                            ],
                            sourceCodeRetention: 'LAST_BUILD',
                            sourceDirectories: [
                                [path: 'frontend/src'],
                                [path: 'cibseven-interfaces/src/main/java'],
                                [path: 'cibseven-webclient-core/src/main/java'],
                                [path: 'cibseven-webclient-web/src/main/java']
                            ]
                        )
                    }
                }
            }
        }

        stage('SAST, frontend') {
            when {
                allOf {
                    branch pipelineParams.primaryBranch
                    expression { params.VERIFY }
                }
            }
            parallel {
                stage('OWASP Dependency-Track') {
                    steps {
                        script {
                            container(Constants.NODE_24_CONTAINER) {
                                script {

                                    sh """
                                        cd ./frontend
                                        npm install --global @cyclonedx/cyclonedx-npm@6.0.0 --ignore-scripts
                                        cyclonedx-npm --output-file bom.xml --output-format XML
                                    """

                                    // Read version from package.json
                                    def packageJson = readJSON file: './frontend/package.json'
                                    env.VERSION = packageJson.version
                                    env.PACKAGE_NAME = packageJson.name
                                    env.DESCRIPTION = packageJson.description

                                    if (env.VERSION.isEmpty()) {
                                        error("Could not find version in package.json")
                                    }

                                    withCredentials([string(credentialsId: Constants.DEPENDENCY_TRACK_CREDENTIALS_ID, variable: 'API_KEY')]) {
                                        dependencyTrackPublisher(
                                            autoCreateProjects: true,
                                            artifact: 'frontend/bom.xml',
                                            projectName: "${env.PACKAGE_NAME}",
                                            projectVersion: "${env.VERSION}",
                                            projectProperties: [
                                                description: "${env.DESCRIPTION}",
                                                tags: ['npm'],
                                                isLatest: true
                                            ],
                                            synchronous: pipelineParams.dependencyTrackSynchronous,
                                            failOnViolationFail: false,
                                            dependencyTrackApiKey: API_KEY
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                stage('Run SonarQube Checks') {
                    steps {
                        script {
                            container(Constants.NODE_24_CONTAINER) {
                                withSonarQubeEnv(credentialsId: Constants.SONARQUBE_CREDENTIALS_ID, installationName: 'SonarQube') {
                                    script {
                                        // Install sonar-scanner
                                        sh '''
                                            echo "Installing sonarqube-scanner ..."
                                            cd ./frontend
                                            npm install -g sonarqube-scanner@4.3.2 --ignore-scripts
                                        '''

                                        // Read version from package.json
                                        def packageJson = readJSON file: './frontend/package.json'
                                        env.VERSION = packageJson.version
                                        env.PACKAGE_NAME = packageJson.name
                                        env.DESCRIPTION = packageJson.description

                                        if (env.VERSION.isEmpty()) {
                                            error("Could not find version in package.json")
                                        }

                                        // Sanitize project key: SonarQube only allows alphanumeric, '-', '_', '.' and ':' characters
                                        // Replace '@' and '/' with '-' to create a valid project key
                                        def sanitizedProjectKey = env.PACKAGE_NAME.replaceAll('@', '').replaceAll('/', '-')

                                        // Run SonarQube analysis
                                        sh """
                                            cd ./frontend
                                            sonar-scanner \
                                                -Dsonar.projectKey=${sanitizedProjectKey} \
                                                -Dsonar.projectName=${env.PACKAGE_NAME} \
                                                -Dsonar.projectVersion=${env.VERSION} \
                                                -Dsonar.sources=src \
                                                -Dsonar.exclusions='**/node_modules/**,**/dist/**,**/build/**,**/*.min.js' \
                                                -Dsonar.javascript.lcov.reportPaths='target/coverage/lcov.info' \
                                                -Dsonar.coverage.exclusions='**/*.test.js,**/*.spec.js,**/*.test.ts,**/*.spec.ts' \
                                                -Dsonar.dependencyCheck.skip=true
                                        """
                                    }
                                }
                                script {
                                    timeout(time: 5, unit: 'MINUTES') {
                                        def qg = waitForQualityGate()
                                        if (qg.status != 'OK') {
                                            echo "WARNING: Quality gate failure: ${qg.status}. Marking stage as unstable without affecting overall build result."
                                            // currentBuild.result = 'UNSTABLE'
                                            catchError(buildResult: null, stageResult: 'UNSTABLE') {
                                                error "Quality gate failure: ${qg.status}"
                                            }                                            
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        stage('SAST, middleware') {
            when {
                allOf {
                    branch pipelineParams.primaryBranch
                    expression { params.VERIFY }
                }
            }
            steps {
                script {
                    stage('Run SonarQube Checks') {
                        script {
                            withSonarQubeEnv(credentialsId: Constants.SONARQUBE_CREDENTIALS_ID, installationName: 'SonarQube') {
                                withMaven() {
                                    sh """
                                        mvn -f ${pipelineParams.pom} \
                                            compile \
                                            org.sonarsource.scanner.maven:sonar-maven-plugin:5.7.0.6970:sonar \
                                            -Dmaven.test.skip \
                                            -DskipTests \
                                            -Dlicense.skipDownloadLicenses=true \
                                            -Dsonar.dependencyCheck.jsonReportPath=target/dependency-check-report.json \
                                            -Dsonar.dependencyCheck.htmlReportPath=target/dependency-check-report.html
                                    """
                                }
                            }
                            timeout(time: 5, unit: 'MINUTES') {
                                script {
                                    def qg = waitForQualityGate()
                                    if (qg.status != 'OK') {
                                        echo "WARNING: Quality gate failure: ${qg.status}. Marking stage as unstable without affecting overall build result."
                                        // currentBuild.result = 'UNSTABLE'
                                        catchError(buildResult: null, stageResult: 'UNSTABLE') {
                                            error "Quality gate failure: ${qg.status}"
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        stage('Deploy to artifacts.cibseven.org') {
            when {
                anyOf {
                    allOf {
                        // Automatically deploy on main branch if version is SNAPSHOT
                        branch pipelineParams.primaryBranch
                        expression { mavenProjectInformation.version.endsWith("-SNAPSHOT") == true }
                        expression { !params.DEPLOY_TO_MAVEN_CENTRAL }
                    }
                    allOf {
                        expression { params.DEPLOY_TO_ARTIFACTS }
                        expression { !params.DEPLOY_TO_MAVEN_CENTRAL }
                    }
                }
            }
            steps {
                script {
                    String deployment = ""
                    if (isPatchVersion()) {
                        if (isSNAPSHOTVersion()) {
                            deployment = "-Dnexus.snapshot.repository.id=mvn-cibseven-private -Dnexus.snapshot.repository=https://artifacts.cibseven.org/repository/private-snapshots"
                        } else {
                            deployment = "-Dnexus.release.repository.id=mvn-cibseven-private -Dnexus.release.repository=https://artifacts.cibseven.org/repository/private"
                        }
                    }

                    // junitPublisher is disabled here because the explicit `junit` step below
                    // already archives the same surefire reports. Leaving both on publishes every
                    // report twice, which showed each test case twice in the Jenkins test report.
                    withMaven(options: [junitPublisher(disabled: true)]) {
                        def skipTestsFlag = params.VERIFY ? "-DskipTests" : ""
                        sh "mvn -T4 -U clean \
                        org.cyclonedx:cyclonedx-maven-plugin:makeAggregateBom \
                        -Dgenerate-frontend-sbom=true \
                        deploy ${skipTestsFlag} ${deployment}"
                    }

                    if (!params.VERIFY) {
                        junit allowEmptyResults: true, testResults: ConstantsInternal.MAVEN_TEST_RESULTS

                        // Show coverage in Jenkins UI. See the 'Maven verify' stage for why
                        // the JaCoCo side reads the aggregate report rather than the per-module
                        // ones, and why this stays a single call.
                        recordCoverage(
                            tools: [
                                [parser: 'COBERTURA', pattern: 'frontend/target/coverage/cobertura-coverage.xml'],
                                [parser: 'JACOCO', pattern: 'cibseven-coverage-aggregate/target/site/jacoco-aggregate/jacoco.xml']
                            ],
                            sourceCodeRetention: 'LAST_BUILD',
                            sourceDirectories: [
                                [path: 'frontend/src'],
                                [path: 'cibseven-interfaces/src/main/java'],
                                [path: 'cibseven-webclient-core/src/main/java'],
                                [path: 'cibseven-webclient-web/src/main/java']
                            ]
                        )
                    }
                }
            }
        }
        
        stage('Deploy to Maven Central') {
            when {
                allOf {
                    expression { params.DEPLOY_TO_MAVEN_CENTRAL }
                    expression { mavenProjectInformation.version.endsWith("-SNAPSHOT") == false }
                }
            }
            steps {
                script {
                    // junitPublisher is disabled here because the explicit `junit` step below
                    // already archives the same surefire reports. Leaving both on publishes every
                    // report twice, which showed each test case twice in the Jenkins test report.
                    withMaven(options: [junitPublisher(disabled: true)]) {
                        withCredentials([file(credentialsId: 'credential-cibseven-gpg-private-key', variable: 'GPG_KEY_FILE'), string(credentialsId: 'credential-cibseven-gpg-passphrase', variable: 'GPG_KEY_PASS')]) {
                            sh "gpg --batch --import ${GPG_KEY_FILE}"
    
                            def GPG_KEYNAME = sh(script: "gpg --list-keys --with-colons | grep pub | cut -d: -f5", returnStdout: true).trim()

                            sh """
                                mvn -T4 -U \
                                    -Dgpg.keyname="${GPG_KEYNAME}" \
                                    -Dgpg.passphrase="${GPG_KEY_PASS}" \
                                    clean \
                                    org.cyclonedx:cyclonedx-maven-plugin:makeAggregateBom \
                                    -Dgenerate-frontend-sbom=true \
                                    deploy \
                                    -Psonatype-oss-release \
                                    -Dskip.cibseven.release="${!params.DEPLOY_TO_ARTIFACTS}"
                            """
                        }
                    }

                    junit allowEmptyResults: true, testResults: ConstantsInternal.MAVEN_TEST_RESULTS
                }
            }
        }

        stage('Release npm bpm-sdk') {
            when {
                allOf {
                    expression { params.RELEASE_BPM_SDK }
                }
            }
            steps {
                script {
                    withCredentials([file(credentialsId: 'credential-cibseven-artifacts-npmrc', variable: 'NPMRC_FILE')]) {
                        withMaven() {
                            npmReleasePackage('bpm-sdk', env.NPMRC_FILE)
                        }
                    }
                }
            }
        }

        stage('Release npm cibseven-components') {
            when {
                anyOf {
                    expression { params.RELEASE_CIBSEVEN_COMPONENTS }
                    allOf {
                        branch pipelineParams.primaryBranch
                        expression { isDevNpmVersion() }
                        expression { isNpmVersionPublished() == false }
                    }
                }
            }
            steps {
                script {
                    withCredentials([file(credentialsId: 'credential-cibseven-artifacts-npmrc', variable: 'NPMRC_FILE')]) {
                        withMaven() {
                            npmReleasePackage('frontend', env.NPMRC_FILE)
                        }
                    }
                }
            }
        }
        
        stage('Create & Push Docker Image') {
            when {
                anyOf {
                    allOf {
                        branch pipelineParams.primaryBranch
                        expression { mavenProjectInformation.version.endsWith("-SNAPSHOT") == true }
                    }
                    expression { params.DEPLOY_ANY_BRANCH_TO_HARBOR == true }
                }
            }
            steps {
                script {
                    withMaven() {
                        // "package" before jib:build is needed to support maven multi module projects
                        // see https://github.com/GoogleContainerTools/jib/tree/master/examples/multi-module
                        //
                        // -Djib.useOnlyProjectCache=true and -Djib.disableUpdateChecks=true are used to speed up the build
                        // and to resolve the build failure which is related to the Jib Maven plugin trying to access a cache directory.
                        // This is a common issue when building Docker images with Jib in Jenkins.
                        //
                        // -Djib.serialize=true - force Jib to run sequentially while allowing the rest of the Maven build to remain parallel.
                        sh """
                            mvn -f ./pom.xml \
                                package \
                                jib:build \
                                -Dmaven.test.skip \
                                -DskipTests \
                                -Dlicense.skipDownloadLicenses=true \
                                -Djib.useOnlyProjectCache=true \
                                -Djib.disableUpdateChecks=true \
                                -Djib.serialize=true \
                                -Dbuild.number=${BUILD_NUMBER}
                        """
                    }
                    //TODO SBOM needed?
//                    if (params.RELEASE_BUILD) {
//                        echo 'Generating and uploading SBOM for image due to release build'
//                        container(Constants.SYFT_CONTAINER) {
//                            withCredentials([string(credentialsId: Constants.DEPENDENCY_TRACK_CREDENTIALS_ID, variable: 'API_KEY')]) {
//                                def files = findFiles(glob: '**/target/jib-image.json')
//                                files.each { file ->
//                                    String image = readJSON(file: file.path).image
//                                    sh "syft ${image} -o cyclonedx-xml=syft-bom.xml -v"
//                                    String[] imageSplit = image.split(':')
//                                    String imageName = imageSplit[0].split('/')[-1]
//                                    String imageVersion = imageSplit[-1]
//                                    dependencyTrackPublisher(
//                                        artifact: 'syft-bom.xml',
//                                        // Add suffix '-image' so previously uploaded bom for java artifact is not
//                                        // overwritten in dependency-track
//                                        projectName: imageName + '-image',
//                                        projectVersion: imageVersion,
//                                        projectProperties: [
//                                            description: mavenProjectInformation.description,
//                                            group: mavenProjectInformation.groupId,
//                                            tags: ['jib']
//                                        ],
//                                        synchronous: false,
//                                        dependencyTrackApiKey: API_KEY
//                                    )
//                                    sh 'rm -f syft-bom.xml'
//                                }
//                            }
//                        }
//                    } else {
//                        echo 'Skipping SBOM generation and upload for image'
//                    }
                }
            }
        }
        
        stage('Deploy Helm Charts to Harbor') {
            when {
                anyOf {
                    allOf {
                        branch pipelineParams.primaryBranch
                        expression { mavenProjectInformation.version.endsWith("-SNAPSHOT") == true }
                    }
                    expression { params.DEPLOY_ANY_BRANCH_TO_HARBOR }
                }
            }
            steps {
                deployHelmChart(
                    path: 'helm/cibseven-webclient',
                    version: mavenProjectInformation.version,
                    appVersion: mavenProjectInformation.version
                )
            }
        }
    }

    post {
        always {
            script {
                echo 'End of the build'
            }
        }

        success {
            script {
                echo '✅ Build successful'
                if (params.RELEASE_BUILD == true) {
                    notifyResult(
                        office365WebhookId: pipelineParams.office365WebhookId,
                        message: "Application was successfully released with version ${mavenProjectInformation.version}"
                    )
                }

				if (params.RELEASE_BPM_SDK) {
					notifyResult(
                        office365WebhookId: pipelineParams.office365WebhookId,
                        message: "✅ bpm-sdk was successfully released to artifacts.cibseven.org with version ${mavenProjectInformation.version}"
                    )
				}

				if (params.RELEASE_CIBSEVEN_COMPONENTS) {
					notifyResult(
                        office365WebhookId: pipelineParams.office365WebhookId,
                        message: "✅ cibseven-components was successfully released to artifacts.cibseven.org with version ${mavenProjectInformation.version}"
                    )
				}
				
            }
        }

        unstable {
            script {
                echo '⚠️ Build unstable'
            }
        }

        failure {
            script {
                echo '❌ Build failed'
                if (env.BRANCH_NAME == pipelineParams.primaryBranch) {
                    notifyResult(
                        office365WebhookId: pipelineParams.office365WebhookId,
                        message: "❌ Build failed on main branch. Access build info at ${env.BUILD_URL}"
                    )
                }
            }
        }

        fixed {
            script {
                echo '✅ Previous issues fixed'
                if (env.BRANCH_NAME == pipelineParams.primaryBranch) {
                    notifyResult(
                        office365WebhookId: pipelineParams.office365WebhookId,
                        message: "✅ Previous issues on main branch fixed. Access build info at ${env.BUILD_URL}"
                    )
                }
            }
        }
    }
}

// - "1.2.0" -> no
// - "1.2.0-SNAPSHOT" -> no
// - "1.2.3" -> yes
// - "1.2.3-SNAPSHOT" -> yes
// - "7.22.0-cibseven" -> no
// - "7.22.1-cibseven" -> yes
def isPatchVersion() {
    List version = mavenProjectInformation.version.tokenize('.')
    if (version.size() < 3) {
        return false
    }
    return version[2].tokenize('-')[0] != "0"
}

def isSNAPSHOTVersion() {
    return mavenProjectInformation.version.endsWith("-SNAPSHOT")
}

def isDevNpmVersion() {
    def packageVersion = sh(
        script: "grep '\"version\"' frontend/package.json | cut -d'\"' -f4",
        returnStdout: true
    ).trim()
    return packageVersion.contains('-dev')    
}

def isNpmVersionPublished() {
    def packageVersion = sh(
        script: "grep '\"version\"' frontend/package.json | cut -d'\"' -f4",
        returnStdout: true
    ).trim()
    def packageName = sh(
        script: "grep '\"name\"' frontend/package.json | cut -d'\"' -f4",
        returnStdout: true
    ).trim()

    def result
    container(Constants.NODE_24_CONTAINER) {
        result = sh(
            script: "cd frontend && npm view ${packageName}@${packageVersion} version || echo 'not found'",
            returnStdout: true
        ).trim()
    }

    echo "Checking if npm package ${packageName} with version ${packageVersion} is published. Result: ${result}"

    return result == packageVersion
}
