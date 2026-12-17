//
//  OAuthService.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import AuthenticationServices
import SwiftUI
import UIKit

@MainActor
class OAuthService: NSObject {
    static let shared = OAuthService()
    
    private var currentContinuation: CheckedContinuation<ASAuthorization, Error>?
    
    private override init() {
        super.init()
    }
    
    // MARK: - Apple Sign In
    
    func signInWithApple() async throws -> ASAuthorization {
        return try await withCheckedThrowingContinuation { continuation in
            currentContinuation = continuation
            
            let request = ASAuthorizationAppleIDProvider().createRequest()
            request.requestedScopes = [.fullName, .email]
            
            let authorizationController = ASAuthorizationController(authorizationRequests: [request])
            authorizationController.delegate = self
            authorizationController.presentationContextProvider = self
            authorizationController.performRequests()
        }
    }
    
    // MARK: - Google Sign In
    
    func signInWithGoogle() async throws -> GoogleSignInResult {
        // Google Sign In будет реализован через GoogleSignIn SDK
        // Пока возвращаем ошибку, что нужно добавить SDK
        throw OAuthError.googleSignInNotConfigured
    }
}

// MARK: - ASAuthorizationControllerDelegate

extension OAuthService: ASAuthorizationControllerDelegate {
    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        currentContinuation?.resume(returning: authorization)
        currentContinuation = nil
    }
    
    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        currentContinuation?.resume(throwing: error)
        currentContinuation = nil
    }
}

// MARK: - ASAuthorizationControllerPresentationContextProviding

extension OAuthService: ASAuthorizationControllerPresentationContextProviding {
    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        if let windowScene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }),
           let window = windowScene.windows.first(where: { $0.isKeyWindow }) ?? windowScene.windows.first {
            return window
        }
        if let windowScene = UIApplication.shared.connectedScenes.first as? UIWindowScene,
           let window = windowScene.windows.first {
            return window
        }
        // Never crash Sign in with Apple if scenes are mid-transition; ASAuthorization needs an anchor.
        return UIWindow(frame: UIScreen.main.bounds)
    }
}

// MARK: - Models

struct GoogleSignInResult {
    let idToken: String
    let accessToken: String?
    let email: String?
    let fullName: String?
    let profileImageURL: String?
}

enum OAuthError: LocalizedError {
    case googleSignInNotConfigured
    case invalidCredentials
    case cancelled
    case unknown(Error)
    
    var errorDescription: String? {
        let L = LocalizationService.shared
        switch self {
        case .googleSignInNotConfigured:
            return L.localizedString("oauthGoogleNotConfigured", table: "errors")
        case .invalidCredentials:
            return L.localizedString("oauthInvalidCredentials", table: "errors")
        case .cancelled:
            return L.localizedString("oauthCancelled", table: "errors")
        case .unknown(let error):
            return error.localizedDescription
        }
    }
}
